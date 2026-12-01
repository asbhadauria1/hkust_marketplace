import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.PasswordHasher;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.services.*;
import com.hkust.marketplace.services.ListingService.BrowseQuery;
import com.hkust.marketplace.services.ListingService.Sort;
import com.hkust.marketplace.store.DataStore;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Measures how the marketplace's algorithms scale (docs/SUPPLEMENTARY_NOTES.md, section 7). It uses
 * the public service API only, the same calls the screens make, on a real SQLite file like the app's
 * own marketplace.db, created in a temporary folder: the app's data is not touched.
 *
 * <p>It reports, for 100 to 20,000 listings: browsing, a filtered search, saving one change,
 * another window taking that change, and an idle tick of the deadline timer; then the time to hash
 * a password; then 100 trials of 8 buyers in two windows claiming one giveaway at the same moment.
 *
 * <p>Run it from the project folder after {@code ./mvnw compile} (macOS / Linux):
 * <pre>
 * java -cp target/classes:$HOME/.m2/repository/org/xerial/sqlite-jdbc/3.54.1.0/sqlite-jdbc-3.54.1.0.jar \
 *      docs/supplementary/ScaleBenchmark.java
 * </pre>
 */
public class ScaleBenchmark {
    private static final String PW = "Password1!";
    private static final String[] WORDS = {"lamp", "calculator", "textbook", "chair", "monitor", "jacket",
            "racket", "notebook", "kettle", "fan", "charger", "tent", "desk", "bicycle", "speaker", "mug"};
    private static final Random RND = new Random(3111);

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("marketplace-bench");
        Path dbFile = dir.resolve("marketplace.db");
        Clock clock = Clock.systemDefaultZone();
        DataStore store = DataStore.open(dbFile, clock);          // a new file: created with the demo data
        Services svc = new Services(store, dir.resolve("photos"));
        Session admin = svc.auth().login("admin@ust.hk", "Admin@1234", UserRole.ADMIN);
        Session seller = svc.auth().login("charlie", PW, UserRole.SELLER);
        Session buyer = svc.auth().login("alice", PW, UserRole.BUYER);

        // A second "window": another store and service layer on the same database file.
        DataStore storeB = DataStore.open(dbFile, clock);

        System.out.println("java " + System.getProperty("java.version") + ", " + Runtime.getRuntime().availableProcessors()
                + " CPUs, " + System.getProperty("os.name"));
        System.out.println();
        System.out.println("| Listings | Rows in DB | DB size | Browse all (ms) | Browse filtered (ms) | One change saved (ms) | Other window re-reads (ms) | Timer tick, nothing due (ms) |");
        System.out.println("|---:|---:|---:|---:|---:|---:|---:|---:|");

        int have = svc.listings().allListings(admin).size();
        for (int target : new int[]{100, 1_000, 5_000, 20_000}) {
            addListings(store, svc, seller, admin, target - have);
            have = target;
            List<Listing> all = svc.listings().browse(buyer, BrowseQuery.all());
            String someId = all.get(all.size() / 2).getId();
            BrowseQuery filtered = new BrowseQuery("lamp", null, ListingType.SELL, new BigDecimal("50"),
                    new BigDecimal("500"), null, Sort.PRICE_LOW_HIGH);

            double browseAll = medianMs(30, () -> svc.listings().browse(buyer, BrowseQuery.all()));
            double browseFiltered = medianMs(30, () -> svc.listings().browse(buyer, filtered));
            double write = medianMs(15, () -> { svc.listings().recordView(buyer, someId); return null; });
            storeB.syncFromDisk();
            double reload = medianMs(10, () -> {
                svc.listings().recordView(buyer, someId);   // window A saves a change ...
                return null;
            }, () -> storeB.syncFromDisk());                    // ... and window B picks it up (timed)
            double tick = medianMs(30, () -> svc.deals().processDeadlines());
            long rows = countRows(dbFile);
            System.out.printf(Locale.ROOT, "| %,d | %,d | %.1f MB | %.2f | %.2f | %.1f | %.1f | %.3f |%n", have, rows,
                    Files.size(dbFile) / 1_048_576.0, browseAll, browseFiltered, write, reload, tick);
        }

        System.out.println();
        double hash = medianMs(10, () -> PasswordHasher.hash(PW));
        String stored = PasswordHasher.hash(PW);
        double verify = medianMs(10, () -> PasswordHasher.verify(PW, stored));
        System.out.printf(Locale.ROOT, "PBKDF2-HMAC-SHA256, 120,000 iterations: hash %.1f ms, verify %.1f ms (median of 10)%n", hash, verify);

        System.out.println();
        concurrency(clock);
        store.close();
        storeB.close();
    }

    /** Adds {@code n} approved listings in one change (one transaction), like many sellers over time. */
    private static void addListings(DataStore store, Services svc, Session seller, Session admin, int n) {
        store.write(() -> {
            for (int i = 0; i < n; i++) {
                ListingType type = RND.nextInt(100) < 60 ? ListingType.SELL : RND.nextInt(100) < 60 ? ListingType.LEND
                        : ListingType.GIVEAWAY;
                String w = WORDS[RND.nextInt(WORDS.length)];
                String title = Character.toUpperCase(w.charAt(0)) + w.substring(1) + " #" + RND.nextInt(100_000);
                String desc = "Used " + WORDS[RND.nextInt(WORDS.length)] + " and " + WORDS[RND.nextInt(WORDS.length)]
                        + ", pick up on campus.";
                Category cat = Category.values()[RND.nextInt(Category.values().length)];
                ItemCondition cond = ItemCondition.values()[RND.nextInt(ItemCondition.values().length)];
                BigDecimal price = type == ListingType.SELL ? BigDecimal.valueOf(10 + RND.nextInt(2000)) : null;
                Duration lend = type == ListingType.LEND ? Duration.ofDays(1 + RND.nextInt(30)) : null;
                MeetupLocation at = MeetupLocation.values()[RND.nextInt(MeetupLocation.values().length)];
                Listing l = svc.listings().create(seller, new ListingDraft(type, title, desc, cat, cond, price, lend, at, null));
                svc.listings().approve(admin, l.getId());
            }
        });
    }

    /** Rows in every table of the database file, counted with SQL. */
    private static long countRows(Path dbFile) throws java.sql.SQLException {
        long n = 0;
        try (java.sql.Connection c = java.sql.DriverManager.getConnection("jdbc:sqlite:" + dbFile);
             java.sql.Statement st = c.createStatement()) {
            for (String t : List.of("users", "seller_meetup_locations", "listings", "listing_photos", "requests", "deals",
                    "reviews", "chat_threads", "chat_messages", "notifications", "listing_reports", "id_counters")) {
                try (java.sql.ResultSet rs = st.executeQuery("SELECT count(*) FROM " + t)) {
                    rs.next();
                    n += rs.getLong(1);
                }
            }
        }
        return n;
    }

    // ------------------------------------------------------------------ concurrency

    private static void concurrency(Clock clock) throws Exception {
        Path dir = Files.createTempDirectory("marketplace-race");
        Path dbFile = dir.resolve("marketplace.db");
        DataStore a = DataStore.open(dbFile, clock), b = DataStore.open(dbFile, clock);
        Services wa = new Services(a, dir.resolve("photos")), wb = new Services(b, dir.resolve("photos"));
        Session admin = wa.auth().login("admin@ust.hk", "Admin@1234", UserRole.ADMIN);
        Session seller = wa.auth().login("charlie", PW, UserRole.SELLER);
        List<String> names = new ArrayList<>(List.of("alice", "bob"));
        for (int i = 3; i <= 8; i++) {
            String u = "buyer" + i;
            wa.auth().register(new AuthService.Registration(UserRole.BUYER, u, "Buyer " + i, PW, PW, null, null, List.of()));
            names.add(u);
        }
        // Buyers 1-4 use window A, buyers 5-8 window B.
        List<Supplier<Session>> who = new ArrayList<>();
        List<Services> where = new ArrayList<>();
        for (int i = 0; i < names.size(); i++) {
            Services w = i < 4 ? wa : wb;
            Session s = w.auth().login(names.get(i), PW, UserRole.BUYER);
            who.add(() -> s);
            where.add(w);
        }
        int trials = 100;
        Map<Integer, Integer> successesPerTrial = new TreeMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(names.size());
        for (int t = 0; t < trials; t++) {
            Listing gift = wa.listings().create(seller, new ListingDraft(ListingType.GIVEAWAY, "Free mug " + t, "A mug",
                    Category.OTHERS, ItemCondition.USED, null, null, MeetupLocation.ATRIUM, null));
            wa.listings().approve(admin, gift.getId());
            CountDownLatch go = new CountDownLatch(1);
            AtomicInteger ok = new AtomicInteger();
            List<Future<?>> fs = new ArrayList<>();
            for (int i = 0; i < names.size(); i++) {
                int k = i;
                fs.add(pool.submit(() -> {
                    go.await();
                    try {
                        where.get(k).requests().submitClaim(who.get(k).get(), gift.getId());
                        ok.incrementAndGet();
                    } catch (ServiceException refused) {
                        // "Sorry, this listing is no longer available."
                    }
                    return null;
                }));
            }
            go.countDown();
            for (Future<?> f : fs) f.get();
            successesPerTrial.merge(ok.get(), 1, Integer::sum);
        }
        pool.shutdown();
        System.out.println("8 buyers claim one giveaway at the same moment (4 in each of two windows on one database), "
                + trials + " trials: successful claims per trial -> number of trials = " + successesPerTrial);
        a.close();
        b.close();
    }

    // ------------------------------------------------------------------ timing

    private static double medianMs(int runs, Supplier<?> work) {
        return medianMs(runs, null, work);
    }

    /** Median wall time of {@code timed} over {@code runs} runs (after warm-up); {@code before} runs untimed first. */
    private static double medianMs(int runs, Supplier<?> before, Supplier<?> timed) {
        for (int i = 0; i < 5; i++) {
            if (before != null) before.get();
            timed.get();
        }
        double[] t = new double[runs];
        for (int i = 0; i < runs; i++) {
            if (before != null) before.get();
            long s = System.nanoTime();
            timed.get();
            t[i] = (System.nanoTime() - s) / 1e6;
        }
        Arrays.sort(t);
        return t[runs / 2];
    }
}

package com.hkust.marketplace.store;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.PasswordHasher;
import com.hkust.marketplace.utils.Format;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Demo data loaded into a new, empty store. Demo accounts (see README.md):
 * admin@ust.hk / Admin@1234 ; buyers alice, bob ; sellers charlie, diana — all
 * with Password1!
 */
public final class SeedData {
        // Public so the login screens show the demo credentials from here, never a copy
        // that goes stale.
        public static final String ADMIN_USERNAME = "admin@ust.hk";
        public static final String ADMIN_PASSWORD = "Admin@1234";
        public static final String DEMO_PASSWORD = "Password1!";
        public static final String DEMO_BUYER = "alice";
        public static final String DEMO_SELLER = "charlie";

        private SeedData() {
        }

        /**
         * An empty marketplace: the admin account alone, so the app can be tested from scratch
         * ("Clear all data" on the welcome screen). Buyers and sellers then register themselves;
         * the admin has no registration screen, so the account is always seeded.
         */
        static void populateAdminOnly(DataStore s, Clock clock) {
                Admin admin = admin(LocalDateTime.now(clock));
                s.users().put(admin.getUsername(), admin);
        }

        private static Admin admin(LocalDateTime registeredAt) {
                return new Admin(ADMIN_USERNAME, "HKUST Marketplace Admin", PasswordHasher.hash(ADMIN_PASSWORD),
                                registeredAt);
        }

        static void populate(DataStore s, Clock clock) {
                LocalDateTime now = LocalDateTime.now(clock);
                String demoHash = PasswordHasher.hash(DEMO_PASSWORD);

                Admin admin = admin(now.minusDays(60));
                Buyer alice = new Buyer(DEMO_BUYER, "Alice Chan", demoHash, now.minusDays(30));
                alice.setResidenceHall("Hall III");
                Buyer bob = new Buyer("bob", "Bob Wong", demoHash, now.minusDays(28));
                bob.setResidenceHall(ResidenceHalls.OFF_CAMPUS);
                Seller charlie = new Seller(DEMO_SELLER, "Charlie Lee", demoHash, now.minusDays(40));
                charlie.setBio("Final-year CSE student selling textbooks and gadgets.");
                charlie.setPreferredMeetupLocations(List.of(MeetupLocation.LIBRARY, MeetupLocation.ATRIUM));
                Seller diana = new Seller("diana", "Diana Ng", demoHash, now.minusDays(35));
                diana.setBio("Selling furniture and lending gadgets before graduation.");
                diana.setPreferredMeetupLocations(List.of(MeetupLocation.STUDENT_HALLS));
                for (User u : List.of(admin, alice, bob, charlie, diana))
                        s.users().put(u.getUsername(), u);

                Listing calculus = listing(s, charlie, ListingType.SELL, "Calculus Textbook (Stewart, 8th ed.)",
                                "Barely used, no highlighting. Perfect for MATH 1013.", Category.TEXTBOOKS,
                                ItemCondition.LIKE_NEW,
                                new BigDecimal("180.00"), null, MeetupLocation.LIBRARY, ListingStatus.LIVE,
                                now.minusDays(6), 14,
                                "calculus.png");
                Listing charger = listing(s, charlie, ListingType.SELL, "MacBook Charger 61W",
                                "Original Apple USB-C charger, works perfectly.",
                                Category.ELECTRONICS, ItemCondition.USED, new BigDecimal("250.00"), null,
                                MeetupLocation.ACADEMIC_CONCOURSE, ListingStatus.LIVE, now.minusDays(4), 9,
                                "charger.png");
                Listing chemistry = listing(s, charlie, ListingType.SELL, "General Chemistry Textbook",
                                "CHEM 1010 textbook with solutions manual.", Category.TEXTBOOKS, ItemCondition.USED,
                                new BigDecimal("120.00"), null, MeetupLocation.LIBRARY, ListingStatus.SOLD,
                                now.minusDays(20), 21,
                                "chemistry.png");
                Listing rejected = listing(s, charlie, ListingType.SELL, "Exam Answers Pack",
                                "Past exam answers.", Category.OTHERS, ItemCondition.NEW,
                                new BigDecimal("50.00"), null, MeetupLocation.ATRIUM, ListingStatus.REJECTED,
                                now.minusDays(2), 0,
                                null);
                rejected.setPostedAt(null);
                rejected.setRejectionReason("Selling exam answers breaks the HKUST academic honesty policy.");

                listing(s, diana, ListingType.GIVEAWAY, "IKEA Desk Lamp", "Good condition, LED bulb included.",
                                Category.FURNITURE, ItemCondition.USED, null, null, MeetupLocation.STUDENT_HALLS,
                                ListingStatus.LIVE, now.minusDays(3), 11, "lamp.png");
                listing(s, diana, ListingType.LEND, "Graphing Calculator TI-84", "Can lend for exam season.",
                                Category.ELECTRONICS, ItemCondition.LIKE_NEW, null, Duration.ofDays(14),
                                MeetupLocation.LG7_CANTEEN,
                                ListingStatus.LIVE, now.minusDays(5), 7, "calculator.png");
                Listing fridge = listing(s, diana, ListingType.SELL, "Mini Fridge", "Works well, needs a clean.",
                                Category.FURNITURE, ItemCondition.USED, new BigDecimal("400.00"), null,
                                MeetupLocation.STUDENT_HALLS,
                                ListingStatus.PENDING_REVIEW, now.minusHours(5), 0, "fridge.png");
                fridge.setPostedAt(null);

                // A completed past deal with a review, so stats and reviews have data.
                Offer pastOffer = new Offer(s.nextId("R"), chemistry.getId(), bob.getUsername(), now.minusDays(18),
                                null,
                                new BigDecimal("100.00"));
                pastOffer.setStatus(RequestStatus.ACCEPTED);
                pastOffer.setRespondedAt(now.minusDays(17));
                s.requests().put(pastOffer.getId(), pastOffer);
                Deal pastDeal = new Deal(s.nextId("D"), pastOffer.getId(), chemistry.getId(), bob.getUsername(),
                                charlie.getUsername(), DealType.PURCHASE, pastOffer.getOfferPrice(), now.minusDays(17),
                                null);
                pastDeal.setStatus(DealStatus.COMPLETED);
                pastDeal.setCompletedDate(now.minusDays(15));
                s.deals().put(pastDeal.getId(), pastDeal);
                Review review = new Review(s.nextId("V"), pastDeal.getId(), chemistry.getId(), bob.getUsername(),
                                charlie.getUsername(), 5, "Very smooth deal, book in excellent condition!",
                                now.minusDays(14));
                s.reviews().put(review.getId(), review);

                // An open offer and its chat thread.
                Offer openOffer = new Offer(s.nextId("R"), calculus.getId(), alice.getUsername(), now.minusHours(3),
                                "Could you do HK$160?", new BigDecimal("160.00"));
                s.requests().put(openOffer.getId(), openOffer);
                ChatThread thread = new ChatThread(s.nextId("T"), calculus.getId(), alice.getUsername(),
                                charlie.getUsername(), now.minusHours(4));
                s.threads().put(thread.getId(), thread);
                message(s, thread, alice, "Hi! Is the calculus book still available?", now.minusHours(4), null);
                message(s, thread, charlie, "Yes it is, happy to meet at the Library.",
                                now.minusHours(3).minusMinutes(30), null);
                message(s, thread, alice, "Offer: HK$160.00 — Could you do HK$160?", now.minusHours(3),
                                openOffer.getId());

                notify(s, charlie, NotificationCategory.DEAL, "New offer received",
                                "Alice Chan offered HK$160.00 for \"" + calculus.getTitle() + "\".", now.minusHours(3),
                                RelatedType.REQUEST, openOffer.getId());
                notify(s, charlie, NotificationCategory.LISTING, "Listing rejected",
                                "\"" + rejected.getTitle() + "\" was rejected. Reason: "
                                                + rejected.getRejectionReason(),
                                now.minusDays(1), RelatedType.LISTING, rejected.getId());
                notify(s, charlie, NotificationCategory.REVIEW, "New rating received",
                                "Bob Wong rated you 5★ for \"" + chemistry.getTitle() + "\".", now.minusDays(14),
                                RelatedType.REVIEW, review.getId());
                notify(s, admin, NotificationCategory.LISTING, "New listing awaiting review",
                                "Diana Ng submitted \"" + fridge.getTitle() + "\" for review.", now.minusHours(5),
                                RelatedType.LISTING, fridge.getId());

                // A counter-offer waiting for the demo buyer's answer in My Deals (Task 1.6).
                Offer countered = new Offer(s.nextId("R"), charger.getId(), alice.getUsername(), now.minusHours(2),
                                "Would you take HK$200?", new BigDecimal("200.00"));
                countered.setCounterPrice(new BigDecimal("230.00"));
                countered.setCounterMessage("It is the original charger, so HK$230 is my lowest.");
                countered.setStatus(RequestStatus.COUNTERED);
                countered.setRespondedAt(now.minusHours(1));
                s.requests().put(countered.getId(), countered);
                notify(s, alice, NotificationCategory.DEAL, "Counter-offer received", charlie.getFullName()
                                + " countered your offer with " + Format.money(countered.getCounterPrice()) + " for \""
                                + charger.getTitle() + "\". Accept or decline it in My Deals.",
                                now.minusHours(1), RelatedType.REQUEST, countered.getId());

                // A returned borrowing the demo buyer has not rated yet: Deal History and Rate
                // Seller (Tasks 1.9, 1.10).
                Listing tent = listing(s, diana, ListingType.LEND, "Two-person Camping Tent",
                                "Light tent for hiking trips; packs into a small bag.", Category.SPORTS_LEISURE,
                                ItemCondition.USED,
                                null, Duration.ofDays(7), MeetupLocation.SOUTH_BUS_STATION, ListingStatus.LIVE,
                                now.minusDays(9), 5,
                                "tent.png");
                BorrowRequest borrow = new BorrowRequest(s.nextId("R"), tent.getId(), alice.getUsername(),
                                now.minusDays(7),
                                "For a weekend hike at Sai Kung.", now.minusDays(6), now.minusDays(3));
                borrow.setStatus(RequestStatus.ACCEPTED);
                borrow.setRespondedAt(now.minusDays(7).plusHours(1));
                s.requests().put(borrow.getId(), borrow);
                Deal borrowed = new Deal(s.nextId("D"), borrow.getId(), tent.getId(), alice.getUsername(),
                                diana.getUsername(),
                                DealType.BORROW, null, now.minusDays(6), now.minusDays(3));
                borrowed.setReminderSent(true);
                borrowed.setStatus(DealStatus.RETURNED);
                borrowed.setCompletedDate(now.minusDays(3).minusHours(2));
                s.deals().put(borrowed.getId(), borrowed);

                // A finished giveaway whose 1★ review the seller flagged, so the Admin's rating
                // moderation (Task 3.8) has a flagged review to hide or keep.
                Listing organiser = listing(s, diana, ListingType.GIVEAWAY, "Desk Organiser",
                                "Wooden desk organiser with three small drawers.", Category.FURNITURE,
                                ItemCondition.USED, null, null,
                                MeetupLocation.STUDENT_HALLS, ListingStatus.GIVEN, now.minusDays(12), 6,
                                "organiser.png");
                Claim pastClaim = new Claim(s.nextId("R"), organiser.getId(), alice.getUsername(), now.minusDays(11),
                                null);
                pastClaim.setStatus(RequestStatus.ACCEPTED);
                pastClaim.setRespondedAt(now.minusDays(10));
                s.requests().put(pastClaim.getId(), pastClaim);
                Deal giveaway = new Deal(s.nextId("D"), pastClaim.getId(), organiser.getId(), alice.getUsername(),
                                diana.getUsername(), DealType.GIVEAWAY, null, now.minusDays(10), null);
                giveaway.setStatus(DealStatus.COMPLETED);
                giveaway.setCompletedDate(now.minusDays(9));
                s.deals().put(giveaway.getId(), giveaway);
                Review flagged = new Review(s.nextId("V"), giveaway.getId(), organiser.getId(), alice.getUsername(),
                                diana.getUsername(), 1,
                                "Total waste of time, the seller is a liar. Never deal with this seller!",
                                now.minusDays(8));
                flagged.setFlag(true, "Personal attack: the organiser was exactly as described in the listing.");
                s.reviews().put(flagged.getId(), flagged);
                notify(s, diana, NotificationCategory.REVIEW, "New rating received",
                                "Alice Chan rated you 1★ for \"" + organiser.getTitle() + "\".", now.minusDays(8),
                                RelatedType.REVIEW, flagged.getId());
                notify(s, admin, NotificationCategory.REVIEW, "Review flagged",
                                "Diana Ng flagged a review by @alice. Reason: " + flagged.getFlagReason(),
                                now.minusDays(7),
                                RelatedType.REVIEW, flagged.getId());

                // An open report on a live listing, so the Admin's report handling (Task 3.7)
                // can be shown
                // (buyers file reports from the listing detail page, Task 1.4).
                ListingReport report = new ListingReport(s.nextId("P"), charger.getId(), bob.getUsername(),
                                "This looks like a counterfeit charger, not an original Apple one.", now.minusHours(6));
                s.reports().put(report.getId(), report);
                notify(s, admin, NotificationCategory.REPORT, "Listing reported",
                                "\"" + charger.getTitle() + "\" was reported by @bob: " + report.getReason(),
                                now.minusHours(6),
                                RelatedType.LISTING, charger.getId());
        }

        private static Listing listing(DataStore s, Seller seller, ListingType type, String title, String description,
                        Category category, ItemCondition condition, BigDecimal price, Duration lending,
                        MeetupLocation meetup, ListingStatus status, LocalDateTime submitted, int views,
                        String seedPhoto) {
                Listing l = new Listing(s.nextId("L"), seller.getUsername());
                l.setListingType(type);
                l.setTitle(title);
                l.setDescription(description);
                l.setCategory(category);
                l.setCondition(condition);
                l.setPrice(price);
                l.setLendingDuration(lending);
                l.setMeetupLocation(meetup);
                l.setStatus(status);
                l.setSubmittedAt(submitted);
                l.setPostedAt(submitted.plusHours(2));
                for (int i = 0; i < views; i++)
                        l.incrementViewCount();
                attachSeedPhoto(s, l, seedPhoto);
                s.listings().put(l.getId(), l);
                return l;
        }

        /**
         * Copies a bundled demo image from /images/seed/ into the photos folder of the
         * store being seeded (beside its data file), if present. A store kept only in
         * memory (unit tests) gets no photos, so seeding never writes outside its own
         * folder, the user's real data folder included.
         */
        private static void attachSeedPhoto(DataStore s, Listing l, String resourceName) {
                Path photos = s.seedPhotoDir();
                if (resourceName == null || photos == null)
                        return;
                try (InputStream in = SeedData.class.getResourceAsStream("/images/seed/" + resourceName)) {
                        if (in == null)
                                return;
                        Path dir = photos.resolve(l.getId());
                        PrivateFiles.createFolders(dir);
                        Path target = dir.resolve(resourceName);
                        Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                        PrivateFiles.restrict(target);
                        l.setPhotos(List.of(new Photo(target.toAbsolutePath().toString(), 1)));
                } catch (IOException ignored) {
                        // Keep listing without a photo if the file cannot be copied
                }
        }

        private static void message(DataStore s, ChatThread thread, User sender, String text, LocalDateTime at,
                        String requestId) {
                ChatMessage m = new ChatMessage(s.nextId("M"), thread.getId(), sender.getUsername(), text, at,
                                requestId);
                s.messages().put(m.getId(), m);
        }

        private static void notify(DataStore s, User to, NotificationCategory category, String title, String message,
                        LocalDateTime at, RelatedType type, String relatedId) {
                Notification n = new Notification(s.nextId("N"), to.getUsername(), category, title, message, at, type,
                                relatedId);
                s.notifications().put(n.getId(), n);
        }
}
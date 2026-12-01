# HKUST Marketplace: supplementary notes for assessment

**COMP3111 Group 25** · BHADAURIA, Aditya Singh (Task 1, Buyer Portal) · Chang Tik Hei (Task 2, Seller Portal, and the shared core) · Abhijeet Chugh (Task 3, Admin Portal)

These notes are for the TA. They present what the [README][readme] does not: the system's distinctive features (the "WoW factors"), an analysis of the algorithms we developed for the tasks, why the app's recommendation gives the results it does, measured performance, and our assumptions and limitations. They end with a [grading map](#10-grading-map) that points from every task to its screen, its service code, its tests and its screenshots. Where the README already explains something fully, we link to it instead of repeating it.

Test, coverage and code figures are for the final commit of 26 Nov 2026. The performance measurements in [section 7](#7-performance-measured) were taken at commit `0d4a7c6`; nothing changed since affects them.

**Contents**

1. [At a glance](#1-at-a-glance)
2. [A 10-minute tour for the grader](#2-a-10-minute-tour-for-the-grader)
3. [System characteristics](#3-system-characteristics)
4. [WoW factors](#4-wow-factors)
5. [Algorithms developed for the tasks](#5-algorithms-developed-for-the-tasks)
6. [The recommendation: a suggested meet-up point](#6-the-recommendation-a-suggested-meet-up-point)
7. [Performance, measured](#7-performance-measured)
8. [Assumptions](#8-assumptions)
9. [Limitations, and what we would do next](#9-limitations-and-what-we-would-do-next)
10. [Grading map](#10-grading-map)

---

## 1. At a glance

| | |
|---|---|
| **Scope** | Every task is implemented: Buyer 1.1–1.10, Seller 2.1–2.9, Admin 3.1–3.8 ([README §7][readme-status]). |
| **Platform** | One desktop app with three portals, in Java 21 and JavaFX 21, built with the Maven Wrapper. |
| **Data** | An embedded SQLite database (`marketplace.db`) with 12 tables, whose foreign keys and `NOT NULL` / `UNIQUE` / `CHECK` rules the database enforces ([schema][schema]). |
| **Code** | 126 source files (11,812 lines) in `models`, `store`, `security`, `services`, `ui`, `controllers` and `utils`, and 22 test files (3,214 lines). |
| **Tests** | 147 JUnit 5 tests, all passing, with 86.2% branch and 96.8% line coverage of the application logic. `./mvnw verify` fails if branch coverage drops below 66% ([README §8][readme-tests]). |
| **Documents** | [README][readme] (setup, rules, data model, non-functional requirements), [screenshots][shots], [JavaDoc][javadoc], [test report][surefire] and [coverage report][jacoco]. |

We re-ran the suite for these notes (JDK 21.0.12, macOS): 147 tests ran with no failures or errors, and branch coverage was the same 1,110 of 1,288 branches. One test, `DataStoreFormatTest.aDataFolderTheAccountMayNotWriteToIsReported`, skips itself when run from an administrator (root) account, which may write anywhere. On an ordinary account it runs and passes.

## 2. A 10-minute tour for the grader

Each step shows one of the features in [section 4](#4-wow-factors) with the demo data ([accounts][readme-accounts]). Start with `./mvnw clean javafx:run` (Windows: `.\mvnw.cmd clean javafx:run`). If the app has run on this computer before, click **Reset demo data** on the welcome screen first. To test from scratch instead, click **Clear all data**: only the admin account is kept, and buyers and sellers register themselves. Test mode is on, so borrowing periods can be a few seconds long.

1. **The recommendation (Task 1.4).** Log in as buyer `alice` (`Password1!`), who lives in Hall III, and open any listing. Under **Details**, *Suggested for you* reads "Student Halls (near Hall III)". Buyer `bob` lives off campus, so he is pointed to the North Bus Station ([section 6](#6-the-recommendation-a-suggested-meet-up-point)).
2. **Two windows, one giveaway (concurrency).** In a second terminal, start the app again. Log in as `alice` in one window and `bob` in the other, and open the giveaway *IKEA Desk Lamp* in both. Press **Claim** in one window, then in the other. The first claim is sent. The second is refused with "Sorry, this listing is no longer available." If a second has passed, that window already shows *Claim Pending* with the button disabled ([section 5.3](#53-concurrency-the-first-claim-wins-in-one-window-or-several)).
3. **Time that passes (the Timer actor).** As `alice`, open *Graphing Calculator TI-84* and choose **Request To Borrow**. Set the start one minute from now and the end 30 seconds after the start. In the other window, log out and log in as seller `diana`, open **Offers & Inbox** and **Accept** the request within that minute. The listing becomes *Lent* at once. About 3 seconds before the end, alice gets *Borrowing due soon*. At the end, the deal becomes *Auto-Returned*, the calculator is *Live* again, and both users are notified ([section 5.5](#55-borrowing-deadlines-the-timer-actor)).
4. **Notifications that open their item.** As `alice`, open **Notifications** and click *Counter-offer received*. My Deals opens with the request outlined in gold. Accept the HK$230 counter-offer, then **Mark as complete** and rate the seller.
5. **Moderation that closes the loop.** Log in as the admin (`admin@ust.hk`, `Admin@1234`). In **Seller Ratings**, the flagged 1★ review offers **Hide rating** (its confirmation shows how the seller's average changes) and **Keep visible (dismiss flag)**. In **All Listings**, open the reports on *MacBook Charger 61W* to dismiss them or remove the listing.
6. **Automated evidence.** `./mvnw verify` runs the 147 tests, including the concurrency tests, writes the test and coverage reports, and checks the coverage threshold.

## 3. System characteristics

```mermaid
flowchart TB
    subgraph W1["One app window (JavaFX)"]
        C["controllers/<br/>one class per screen (buyer, seller, admin)"]
        U["ui/<br/>components shared by all portals"]
        T["DeadlineScheduler<br/>the Timer actor"]
        S["services/: the app's API<br/>10 services + AccessGuard (role-based access control)"]
        D["store/DataStore<br/>one fair lock, working copy, one transaction per change"]
        C --> S
        U --> S
        T --> S
        S --> D
    end
    DB[("marketplace.db<br/>SQLite, 12 tables")]
    W2["Another app window<br/>(same data folder)"]
    D -- "BEGIN IMMEDIATE … COMMIT" --> DB
    W2 -. "the same, after re-reading<br/>when PRAGMA data_version changed" .-> DB
```

- **Layered, with one place per rule.** Screens call services only and never touch data. Every business rule lives in one service, every input limit in `AppConfig`, every access check in `AccessGuard`.
- **Guarded at the API, not just in the UI.** Every service method that changes data or reads anything private checks the caller's session, role and ownership ([README §9][readme-nfr]).
- **State-driven.** Listings, requests and deals each have a status, and the services allow only the transitions in [section 5.2](#52-life-cycles-of-listings-requests-and-deals).
- **Event-driven notifications.** Each notification belongs to one of 7 categories and points to the record it is about, so clicking it opens that item.
- **Time-driven.** A background Timer actor (UC-B12) acts on deadlines without anyone clicking.
- **Durable and shared.** All data is in one SQLite file. Each change is a transaction, and several windows may use the file at once.
- **Nothing is hard-deleted.** Deleting a listing or an account changes its status, so deals, ratings and chat history stay complete.
- **One look across portals.** The three portals share one stylesheet and the components in `ui/` ([README §9][readme-nfr]).

## 4. WoW factors

What goes beyond a working implementation of the tasks, with where to see it.

1. **Several windows, one truth.** Two copies of the app (a buyer in one window, a seller in another) can work on the same data at the same time, and no change is lost or applied twice. Each change is an SQLite transaction started with `BEGIN IMMEDIATE`, and it first re-reads the data if another window has committed since (`PRAGMA data_version`).
   *Evidence:* [`TwoWindowsTest`][t-two]. In our stress run of 100 trials, 8 buyers in two windows claimed one giveaway at the same instant, and every trial had exactly one successful claim ([section 7](#7-performance-measured)).
2. **All-or-nothing saving that writes only what changed.** Services change plain Java objects. The store works out which rows changed and writes only those, in one transaction. If anything fails (a broken rule, a refused foreign key, a full disk), the transaction is rolled back and the objects in memory are restored exactly ([section 5.4](#54-saving-data-all-or-nothing-transactions-that-write-only-what-changed)).
   *Evidence:* [`SaveSafetyTest`][t-save], [`DataStoreFormatTest`][t-format].
3. **Sessions that cannot be forged.** A session comes only from a successful login. It carries a random 256-bit token that only the issuing `AccessGuard` accepts, and it ends at logout. No screen or other code can make itself an admin session ([section 5.7](#57-security-passwords-sessions-and-access-control)).
   *Evidence:* [`AuthAndAccessTest`][t-auth].
4. **A database that protects itself.** A damaged file, another program's database or one with another version of the tables is never read as ours: it is set aside as `marketplace.db.bak`. A database deleted while the app runs is written again from the window's data. On macOS and Linux the data folder and its files are private to the computer account (`rwx------` and `rw-------`), and user text always reaches SQLite as a bound parameter, never as SQL.
   *Evidence:* [`DataStoreFormatTest`][t-format], [`TwoWindowsTest`][t-two].
5. **Time that actually passes.** The Timer actor sends a due-date reminder once per borrowing, returns overdue borrowings automatically, recorded at their exact due time, and closes borrow requests that can no longer become deals. Test mode shrinks these timings to seconds so they can be watched (tour step 3).
   *Evidence:* [`DealAndReviewTest`][t-deal], [`TimerStatsAndNotificationsTest`][t-timer], [`EdgeCaseRulesTest`][t-edge].
6. **Passwords handled properly.** The strength rules count Unicode characters (an emoji is one character, É is a capital letter). Passwords are hashed with PBKDF2-HMAC-SHA256 using a per-password salt and 120,000 iterations (about 28 ms per hash on our machine) and compared in constant time. A failed login never says whether the username or the password was wrong.
   *Evidence:* [`PasswordTest`][t-pw], [`AuthAndAccessTest`][t-auth].
7. **A UI that keeps the user's work.** A form lists every problem at once, and a dialog stays open with its input when the service refuses a value. Background refreshes never wipe typing or filters. Search results follow each keystroke. Sizes come from the content and the font (`ui/Fit`, em units in the stylesheet), and the logo is drawn from its SVG, so it is sharp at any size.
   *Evidence:* screenshots [30][s30], [46][s46], [54][s54]; README §5, rules 3, 5, 6 and 7.
8. **An explainable recommendation.** The listing page suggests a meet-up point from the buyer's residence and gives the reason ("near Hall III"). It also says when the suggestion is the seller's own meet-up location ([section 6](#6-the-recommendation-a-suggested-meet-up-point)).
9. **Moderation that closes loops.** The design had only Hide and Unhide for ratings. We added **Keep visible (dismiss flag)**, so a flagged rating the admin finds acceptable does not stay flagged forever. Hiding shows how the seller's average will change before it is confirmed. A review can be flagged once, and that still holds after the admin has decided.
   *Evidence:* [`AdminPortalTest`][t-admin], [`EdgeCaseRulesTest`][t-edge], screenshot [28][s28].
10. **Engineering discipline.** 147 tests, including concurrency tests (2 and 8 buyers claiming at once, a seller accepting two offers at once), a coverage gate in the build, JavaDoc for every class, and every design decision and TA clarification recorded in [README §6][readme-decisions].

## 5. Algorithms developed for the tasks

### 5.1 Browsing, searching and filtering

**Tasks 1.3, 1.9, 3.3, 3.5, 3.7 and 3.8.** Code: [`ListingService.browse`][listing-svc] and the shared helper [`Search`][search].

**Algorithm (Browse Marketplace):**

1. The price range is checked before the store lock is taken. A negative bound, or a minimum above the maximum, is refused with the UC-B03 A3 message, and nothing else runs.
2. Under the read lock, one pass over the listings keeps a listing only if every chosen criterion holds:
   - it is on the marketplace: *Live*, *Reserved* or *Lent*, approved, and its seller's account is active;
   - the keyword, trimmed and lower-cased, appears in the title or the description;
   - its category, type and condition equal the chosen ones;
   - when either price bound is set, it has a price (so it is a Sell listing) and the price lies within the bounds, both included.
3. The matches are sorted, newest approval first by default. When sorting by price, unpriced listings (Lend, Giveaway) come last in both directions. Java's stream sort is stable, so listings that tie keep the order in which they were created.

**Why it gives the right results:**

- A blank criterion means "any", so an empty search shows every marketplace listing.
- Lower-casing uses `Locale.ROOT`, so matching does not depend on the computer's language setting. (In a Turkish locale, for example, "I" would otherwise lower-case to a dotless "ı".)
- *Reserved* and *Lent* listings stay visible with their availability, so buyers see what exists. The action buttons are enabled only while a listing is available.

**Complexity:** for *n* listings, Θ(*n*) predicate checks, plus, for a keyword of length *k*, at most O(*n*·*ℓ*·*k*) character comparisons and close to O(*n*·*ℓ*) in practice (*ℓ* is the length of a listing's text), plus O(*m* log *m*) to sort the *m* matches. We use no index because none is needed at campus scale: with 20,000 listings, a full browse takes about 2–2.5 ms and a filtered keyword search about 3–4.5 ms ([section 7](#7-performance-measured)). That is well under the time between two keystrokes, which is why the results can follow each one.

**The other searches** (Deal History, Manage All Users, All Deals Record, Manage All Listings and Seller Ratings) share the rules in `Search`:

- a keyword is trimmed and matched case-insensitively as a substring, and a blank keyword matches everything;
- a user filter matches the username or the name shown, so "Deleted user" finds a deleted account's deals;
- a date range includes both end days, and a start after the end is reported as invalid (the A2 alternative flows).

Each date range applies to the date its task names: the completion or return date in Deal History, the start date (when the request was accepted) in All Deals Record, and the rating date in Seller Ratings.

### 5.2 Life cycles of listings, requests and deals

**Tasks 1.5, 1.6, 2.3, 2.4, 2.5, 3.2 and 3.7.** Code: [`ListingService`][listing-svc], [`RequestService`][request-svc] and [`DealService`][deal-svc]. Every transition below happens inside the store lock, after the current state has been checked again.

**Listing**

```mermaid
stateDiagram-v2
    direction LR
    state "Pending Review" as Pending
    [*] --> Pending: seller submits
    [*] --> Live: admin adds for a seller
    Pending --> Live: admin approves
    Pending --> Rejected: admin rejects (reason)
    Rejected --> Pending: seller edits
    Live --> Pending: seller edits
    Live --> Reserved: offer or claim accepted
    Live --> Lent: borrow request accepted
    Reserved --> Sold: buyer completes purchase
    Reserved --> Given: buyer completes claim
    Lent --> Live: returned or auto-returned
    Pending --> Deleted: seller deletes
    Live --> Deleted: seller deletes
    Rejected --> Deleted: seller deletes
```

In addition, the admin can **Remove** a listing in any state except *Removed* and *Deleted*. A *Lent* listing can be removed only before its borrowing starts, since after that the item must come back first. Removing a listing cancels its open requests and any deal in progress, and notifies the seller and the buyers concerned. Deleting a seller's account removes their listings that are not locked.

**Request (offer, borrow request or claim)**

```mermaid
stateDiagram-v2
    direction LR
    [*] --> Pending: buyer sends it
    Pending --> Accepted: seller accepts (deal created)
    Pending --> Countered: seller counters (not claims)
    Pending --> Declined: seller declines
    Countered --> Accepted: buyer accepts counter (deal created)
    Countered --> Declined: buyer declines counter
    Pending --> Cancelled: cancelled (see below)
    Countered --> Cancelled: cancelled (see below)
```

Accepting one request also declines every other open request on the same listing. An open request is **cancelled**, and its buyer or seller notified, when:

- the buyer withdraws it (only while it is *Pending*);
- the seller edits or deletes the listing, or the admin removes it or changes its type;
- the buyer's or the seller's account is deactivated or deleted;
- a borrow request's period ends before the seller answers, or a counter-offer's period starts or ends before the buyer accepts it (the Timer, [section 5.5](#55-borrowing-deadlines-the-timer-actor)).

**Deal**

```mermaid
stateDiagram-v2
    direction LR
    state "In Progress" as IP
    state "Auto-Returned" as AR
    [*] --> IP: request accepted
    IP --> Completed: buyer marks complete (purchase, giveaway)
    IP --> Returned: buyer returns (borrowing, after its start)
    IP --> AR: Timer, at the due time
    IP --> Cancelled: admin removes the listing
```

**Invariants the services maintain:**

1. *At most one deal in progress per listing.* Accepting needs a *Live* listing, and creating the deal makes it *Reserved* or *Lent* in the same step.
2. *At most one open request per buyer per listing.*
3. *A giveaway with a pending claim takes no other claim.* It shows *Claim Pending*.
4. *Accepting a request declines every other open request on the listing*, and each of those buyers is notified.
5. *One deal per accepted request, and one rating per deal.* The schema enforces both with `UNIQUE` too.
6. *A locked listing (Reserved, Lent, Sold, Given, Removed or Deleted) cannot be edited or deleted by its seller.*
7. *Every reference stays valid.* Nothing is hard-deleted, and the database checks every foreign key when a change is committed.

The transitions are tested in [`RequestFlowTest`][t-flow], [`RequestRulesTest`][t-req], [`EdgeCaseRulesTest`][t-edge], [`ListingRulesTest`][t-listing] and [`DealAndReviewTest`][t-deal].

### 5.3 Concurrency: the first claim wins, in one window or several

**The problem.** Two buyers press **Claim** on the same giveaway at the same moment, or a seller accepts two offers at once. A plain check-then-act ("is it available? then claim it") is a race that both can win.

**Within one window** (the JavaFX thread and the timer thread; the tests use up to 8 threads), every read and change goes through [`DataStore`][datastore]`.read` / `.write`, which hold one `ReentrantLock`. Each service checks the state again inside the lock before acting, so the check and the act are one atomic step: the second claim finds the pending claim and is refused. The lock is fair (the longest-waiting thread goes next), so no thread waits indefinitely.

**Across windows** (separate processes), a change begins with `BEGIN IMMEDIATE`, which takes SQLite's write lock, waiting up to 10 s if another window is saving. Still holding it, the store compares `PRAGMA data_version` with the version it last read and reloads the tables if another window has committed since. The change and its `COMMIT` then happen under that lock. So every change starts from the latest committed data, and changes from all windows run one at a time: the result is the same as running them one after another (it is serialisable).

**Evidence:**

- [`RequestFlowTest`][t-flow]: 2 and 8 threads claiming one giveaway; two threads accepting two offers on one listing, which makes exactly one deal.
- [`TwoWindowsTest`][t-two]: two stores on one database file.
- Our stress run: 100 trials, each with 8 buyers (4 in each of two windows) claiming one giveaway at the same instant; exactly one claim succeeded in all 100 trials ([section 7](#7-performance-measured)).

**Cost:** changes are serialised, but each takes only about 3–7 ms with up to 1,000 listings.

### 5.4 Saving data: all-or-nothing transactions that write only what changed

**Every task that changes data.** Code: [`DataStore`][datastore], [`Rows`][rows], [`Database`][database] and [`Table`][table].

```mermaid
flowchart TD
    A["store.write(change): first reload the tables<br/>if another window has committed since"] --> B["BEGIN IMMEDIATE<br/>(check PRAGMA data_version again inside)"]
    B --> C["Run the change on the records in memory<br/>(a write inside it joins this one)"]
    C --> D["Turn the records into rows and<br/>compare them with the rows last saved"]
    D --> E["DELETE the rows that are gone (children first),<br/>UPSERT the rows that are new or changed"]
    E --> F["COMMIT: the new rows become the saved rows"]
    C -- "a rule is broken" --> X["ROLLBACK, and rebuild the records<br/>from the rows last saved"]
    E -- "the database refuses<br/>(reference, CHECK, full disk)" --> X
```

- **Atomic, including nested changes.** A write inside another write is part of it. For example, a formal offer sent from the chat creates the offer and its chat message, and the two are saved or undone together.
- **Minimal writes.** Only rows that are new, changed or gone are written, and a change that changes nothing writes nothing. Foreign keys are checked at `COMMIT` (`DEFERRABLE INITIALLY DEFERRED`), so one change may add a record and the records pointing to it in any order.
- **Exact undo.** After a failure, the records in memory are rebuilt from the rows the database holds, so the app's state is exactly the last committed one.
- **Safe SQL.** Every value is a bound parameter, so text a user types is never run as SQL.
- **Complexity:** each change costs Θ(*R*) to turn the records into rows and compare them (*R* is the number of rows in the database), plus O(*k*) SQL statements for the *k* rows that changed. We measured 3–7 ms per change with up to 1,000 listings, and 51–64 ms with 20,000 listings (60,000 rows) ([section 7](#7-performance-measured)).
- **Why this design:** the business rules stay plain Java with no SQL in them, every operation is atomic without extra code, and the behaviour is easy to test. The price is the Θ(*R*) cost per change. If the data grew much larger, the same API could track changed records instead of comparing all rows ([section 9](#9-limitations-and-what-we-would-do-next)).

### 5.5 Borrowing deadlines: the Timer actor

**UC-B12, Tasks 1.5, 1.6 and 2.5.** Code: [`DealService.processDeadlines`][deal-svc], [`DeadlineScheduler`][scheduler] and [`RequestService`][request-svc].

On every tick (1 s in test mode, 1 min otherwise), the app takes the changes other windows have saved and then runs:

```text
processDeadlines(now):
    if no borrowing needs action and no borrow request has expired:   -- read lock only, nothing written
        return false
    in one write transaction:
        for each borrowing d that is In Progress:
            if now >= d.due:
                d becomes Auto-Returned, completed at d.due; its listing becomes Live again
                notify the buyer and the seller
            else if not d.reminded and now >= d.start and now >= d.due - reminderWindow:
                d.reminded = true; notify the buyer "due soon"
        cancel the borrow requests that can no longer become deals, and notify both sides
    return true                                                         -- open screens refresh
```

**Properties:**

- **A reminder is never sent twice.** The *reminded* flag is saved with the deal, so a reminder is not repeated after a restart or by a second window, whose transaction reads the deal again first.
- **History is accurate.** An auto-return is recorded at the due time, not at the tick that found it. If the app was closed at the due time, the first tick after the next start returns the item, still recorded at the due time.
- **Nothing is returned before it began.** A borrowing may be accepted for a later start. Its reminder waits until it has started, and the buyer can return the item only after the start.
- **The agreed length is kept.** A start entered as "now" may have passed by the time the seller accepts (there is one minute of grace). The deal then starts at acceptance and its due time moves by the same amount: `due = start' + (end − start)`.
- **Stale requests close themselves.** A borrow request the seller has not answered by the end of its period is cancelled, and so is a counter-offer whose period has started or ended before the buyer accepted it. Both sides are notified, so the buyer is never blocked from asking again.
- **It is cheap.** When nothing is due (almost always), a tick is a read-only scan costing under 0.02 ms ([section 7](#7-performance-measured)).

| Setting (`AppConfig`) | Test mode | Normal |
|---|---|---|
| Shortest borrowing period or lending duration | 5 s | 1 hour |
| Reminder sent before the due time | 3 s | 24 hours |
| Timer tick | 1 s | 1 minute |
| Latest start of a borrowing | 30 days ahead | 30 days ahead |
| Longest lending duration | 365 days | 365 days |

### 5.6 Ratings, moderation and seller statistics

**Tasks 1.10, 2.8, 2.9 and 3.8.** Code: [`ReviewService`][review-svc] and [`StatsService`][stats-svc].

- **Average rating** is the mean of the stars of the seller's visible (not hidden) reviews, shown with their count. With no visible review, no average is shown.
- **Once each.** A buyer rates once per finished deal (completed, returned or auto-returned); the schema also requires `UNIQUE (deal_id)`. A seller replies once. A seller flags a review once, using `wasFlagged = flagged OR flagReason is set`: the reason is kept after the admin decides, so a past flag is remembered without an extra column.
- **Moderation** is reversible: hide and unhide. Before confirming, the admin sees the seller's average before and after.
- **Seller statistics** (Task 2.8):
  - per listing: views, offers, borrow requests, claims and finished deals;
  - the totals of those figures, and finished deals by type (the pie chart);
  - a bar chart with one row per listing, labelled with unique titles (a repeated title gets " (2)", " (3)"…).
- **Statistics cost** O(*L*·(*Q*+*D*)) for *L* listings, *Q* requests and *D* deals, which is trivial at the scale of one seller.
- **A view** is counted each time a buyer opens the detail page of a listing they may see. Refreshing the page does not count again, and sellers' and the admin's views are not counted.

### 5.7 Security: passwords, sessions and access control

**Tasks 1.1, 1.2, 2.1, 2.2 and 3.1, and the non-functional requirements.** Code: [`PasswordPolicy`][pw-policy], [`PasswordHasher`][pw-hasher], [`AccessGuard`][guard] and [`Session`][session].

**Strength rules.** `PasswordPolicy.unmetRules` counts Unicode code points. It checks each rule on its own and returns every unmet rule, so one message lists them all.

**Hashing:**

- PBKDF2WithHmacSHA256, with a 16-byte random salt, 120,000 iterations and a 256-bit result.
- It is stored as `pbkdf2$<iterations>$<salt>$<hash>`. Because the iteration count is stored with the hash, it can be raised later without breaking existing passwords.
- Hashes are compared in constant time (`MessageDigest.isEqual`).
- Hashing runs outside the store lock, so a slow hash never holds up other work.

**Sessions.** A login issues a session with a 256-bit `SecureRandom` token and registers it with the guard. `Session` has no public constructor, and logging out revokes the session.

**Access check.** `AccessGuard.require` checks, in this order:

1. the session was issued by this guard and has not ended;
2. its account still exists;
3. the account's role is the session's role;
4. the account is active;
5. the role is allowed for this operation.

The service then checks ownership: the seller's own listing, the buyer's own request or deal, or a participant of the chat. A user deactivated mid-session is refused at their next action.

**Login.** An unknown username and a wrong password get the same message. The "wrong portal" message appears only after the password is verified, so it reveals nothing to someone who does not know the password.

## 6. The recommendation: a suggested meet-up point

**Task 1.4, UC-B04.** Code: [`MeetupLocation.nearestTo`][meetup] and `ListingDetailView.suggestion`. Test: [`BuyerPortalTest`][t-buyer]`.aMeetUpPointIsSuggestedFromTheBuyersResidence`. Screenshot: [42][s42].

| The buyer's residence (from registration or profile) | Suggested meet-up point |
|---|---|
| A hall: Hall I to Hall IX, UG Hall X or Jockey Club PG Hall | Student Halls |
| Off-campus | North Bus Station |
| Not given | No suggestion |

The listing page shows the suggestion with its reason, for example "Student Halls (near Hall III)". If the seller also chose that place as the listing's meet-up location, it adds ", the listing's own meet-up location".

![A listing's page as seen by alice, who lives in Hall III: under Details, "Suggested for you: Student Halls (near Hall III)"](screenshots/42-buyer-listing-detail.png)

*Screenshot 42: the suggestion as alice, who lives in Hall III, sees it under **Details**.*

**Results with the demo data:** `alice` (Hall III) is pointed to the Student Halls, `bob` (off-campus) to the North Bus Station, and a buyer who gave no residence sees no suggestion.

**Why these results are right:**

1. **They save the buyer a trip, using the only location the buyer gives.** Hall residents already live at the Student Halls. Off-campus students arrive by public transport. HKUST's visitor page lists bus and minibus routes from Choi Hung, Hang Hau, Tiu Keng Leng and Sai Kung that let passengers off at the main entrance [[1]][src-visit], which is the northern one [[2]][src-main], where the North Bus Station is.
2. **They always name a real meet-up point.** The suggestion is one of the seven predefined locations shared by all portals, so buyer and seller always mean the same place.
3. **They are advisory and explained.** The suggestion never replaces the seller's chosen meet-up location. It shows its reason and says when it agrees with the seller's choice, so the buyer can judge it.
4. **They respect privacy.** The residence field is optional. The suggestion uses nothing else (no tracking), and without a residence there is no suggestion.
5. **They are deterministic and tested.** The same residence always gives the same point, and the mapping is a pure function covered by a unit test.

**Limitations and the next step.** The mapping has only two outcomes. It does not use the seller's preferred meet-up locations, which every seller profile stores, or the distances between the halls and the seven points. Other routes (bus 91M from Hang Hau and Po Lam, and minibuses 11 from Hang Hau, 12 from Po Lam and 104 from Ngau Tau Kok) let passengers off at the southern entrance instead [[1]][src-visit], so for those commuters the South Bus Station may be nearer. The next step would be a small hall-to-meet-up-point distance table, used to choose the seller's preferred location that is nearest to the buyer.

**Other ordered results, and why they are in that order:**

| List | Order | Why |
|---|---|---|
| Browse Marketplace | Newest approval first, or by price | Fresh listings first; unpriced listings last when sorting by price ([5.1](#51-browsing-searching-and-filtering)) |
| Listing Review (admin) | Oldest submission first | First come, first reviewed |
| My Deals, Deal History, All Deals Record | Newest first | Recent activity matters most; history by completion date, the record by start date |
| Chat messages and chat search | Oldest first | The order of the conversation |
| Chat inbox | Most recent activity first | Active conversations first |
| Notifications | Newest first | The latest events first |
| Seller Ratings Overview | Sellers by name, then ratings newest first | Easy to find a seller; recent ratings first |

## 7. Performance, measured

The app is meant for a campus, so the question is how much headroom its simple, in-memory design leaves. We measured it through the public service API, the same calls the screens make, on a real SQLite file like the app's own `marketplace.db`. Each listing also brings two notifications (to the admin on submission, and to the seller on approval), so there are about three rows per listing. Times are the median of 10 to 30 runs after warm-up, and the table gives the range over three separate runs.

| Listings | Rows in the database | File size | Browse all | Filtered search | Save one change | Another window takes the change | Idle timer tick |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 100 | 329 | 0.2 MB | 0.19–0.25 ms | 0.14–0.26 ms | 2.7–3.9 ms | 7–10 ms | < 0.02 ms |
| 1,000 | 3,029 | 0.6 MB | 0.30–0.43 ms | 0.34–0.72 ms | 4.5–7.1 ms | 26–30 ms | < 0.02 ms |
| 5,000 | 15,029 | 2.7 MB | 0.85–1.13 ms | 0.98–1.15 ms | 12–20 ms | 93–109 ms | < 0.02 ms |
| 20,000 | 60,029 | 10.6 MB | 1.9–2.5 ms | 3.3–4.5 ms | 51–64 ms | 428–500 ms | < 0.02 ms |

*Filtered search* combines a keyword, a type, a price range and a sort by price. *Idle timer tick* is a tick of the Timer with nothing due.

| Other measurements | Result |
|---|---|
| Hashing or verifying a password (PBKDF2-HMAC-SHA256, 120,000 iterations) | About 28 ms each (median of 10) |
| 8 buyers, 4 in each of two windows on one database, claim one giveaway at the same instant; 100 trials | Exactly 1 successful claim in all 100 trials |

**What the numbers say:**

- **Reads are fast and grow linearly.** Even with 20,000 listings, a search takes under 5 ms, so results can follow each keystroke.
- **A change costs time in proportion to the whole database** (section 5.4). That is 3–7 ms with up to 1,000 listings and 51–64 ms with 20,000: still interactive, but the first thing we would optimise for a larger system.
- **Another window re-reads everything after a commit.** That takes about 30 ms or less with up to 1,000 listings, and 0.43–0.5 s with 20,000.
- **The Timer costs almost nothing when idle,** so a tick every second is affordable.
- **A login takes about 28 ms of hashing.** That is deliberate, since it makes guessing passwords slow, and a user does not notice it.

**Environment:** a cloud Linux virtual machine with 2 vCPUs (Intel Xeon, 2.3 GHz), OpenJDK 21.0.13 and the SQLite file on a local disk. Absolute times will differ on other machines; the growth rates are the point.

**To reproduce** (macOS or Linux), run `./mvnw compile`, then:

```sh
java -cp target/classes:$HOME/.m2/repository/org/xerial/sqlite-jdbc/3.54.1.0/sqlite-jdbc-3.54.1.0.jar docs/supplementary/ScaleBenchmark.java
```

The program is [`ScaleBenchmark.java`][bench]. It uses temporary files only and leaves the app's own data alone.

## 8. Assumptions

| # | Assumption | Why | Where |
|---|---|---|---|
| A1 | The app runs on one computer. Several windows on that computer may share one data folder. | It is a desktop JavaFX project, and the TA confirmed that a database is required, local or online. | `DataStore`, [README §1][readme-setup] |
| A2 | There is one admin account, created with the demo data and kept, with its seeded password, by **Clear all data**. Admins cannot register. | The brief gives the admin no registration. | `SeedData`, `AuthService.register` |
| A3 | A username is unique across all roles and is not case-sensitive. A person who both buys and sells uses two accounts. | Each role has its own portal and its own login. | `Validate.username`, the `users` table |
| A4 | Amounts are in HK$, with at most 2 decimals, above 0 and at most 1,000,000. They are stored as exact decimals. | Money must not suffer floating-point rounding. | `Validate.price`, [schema][schema] |
| A5 | Times are the computer's local time. | All users are on one campus, and Hong Kong does not use daylight saving time. | `Services.now` |
| A6 | A giveaway is claimed in one action and then approved or declined by the seller. While a claim is pending, no one else can claim it. | The TA accepted either first come, first served or seller approval. | `RequestService.submitClaim` |
| A7 | A counter-offer changes the price (Sell) or the period (Lend), and must differ from the request. A claim can only be accepted or declined. | A counter equal to the request would be an acceptance, which has its own button. | `RequestService` |
| A8 | A borrowing starts within 30 days and lasts from 5 s (test mode) or 1 hour up to the listing's lending duration, at most 365 days. A borrow request can be accepted only until its start. | An accepted borrowing makes the listing *Lent* at once, and the deal keeps the period the buyer asked for. | `AppConfig`, `RequestService.accept` |
| A9 | Deleting a listing or an account is a soft delete. Their history stays and shows "Deleted user". | Chat history must be kept, and deals and ratings must stay consistent. | `ListingService.delete`, `UserService.deleteUser` |
| A10 | Deactivating an account cancels its open requests (and those on a seller's listings), but deals in progress continue. | Nobody could answer those requests, and a pending claim would lock a giveaway. | `UserService.setActive` |
| A11 | A view is a buyer opening a listing's detail page. Statistics on views and requests cover the seller's current listings. Completed deals count every finished deal, including those on listings deleted later. | Statistics measure buyers' interest, and a deal that happened stays counted. | `ListingService.recordView`, `StatsService` |
| A12 | The meet-up suggestion uses only the buyer's stated residence. | Privacy, and a predictable result ([section 6](#6-the-recommendation-a-suggested-meet-up-point)). | `MeetupLocation.nearestTo` |
| A13 | Passwords use PBKDF2 instead of BCrypt. System-wide announcements, favourites and following are left out. | All three were confirmed with the TA; favourites and following are for H-track groups. | [README §6][readme-decisions] |
| A14 | Test mode is on by default, so borrowings can be seconds long for the demo. | It makes the Timer visible in a demo. `-Dmarketplace.testMode=false` gives the real timings. | `AppConfig.TEST_MODE` |

## 9. Limitations, and what we would do next

| Limitation | Effect | What we would do next |
|---|---|---|
| **One computer.** This is not a client–server system, and the data folder should not be on a network drive: SQLite's file locking is unreliable on many network file systems [[3]][src-sqlite-net]. | Users on different computers do not see each other's listings. | Put a small server in front of the same services (the service layer is already the API boundary), with a server database. |
| **Each change compares all rows, and another window re-reads all rows after a commit** ([5.4](#54-saving-data-all-or-nothing-transactions-that-write-only-what-changed)). | About 50–65 ms per change and 0.4–0.5 s per re-read with 20,000 listings; imperceptible at campus scale ([section 7](#7-performance-measured)). | Track changed records instead of comparing all rows, reload only the tables that changed, and run indexed SQL queries for large lists. |
| **Search is exact substring matching.** There is no relevance ranking, typo tolerance or synonyms. | "calc" finds "Calculator", but "calculater" finds nothing. | SQLite's FTS5 full-text index, with ranking. |
| **The Timer runs only while the app is open,** and acts within one tick (1 s in test mode, 1 min otherwise). | A borrowing that ends while no window is open is returned at the next start (still recorded at its due time), so its reminder may come late. | A server-side scheduler. |
| **No password recovery or lock-out.** The admin cannot reset a password, nothing slows repeated wrong passwords, and an unknown username is answered sooner than a wrong password because no hash is computed for it. | A user who forgets their password needs a new account. The timing could reveal which usernames exist, but only to someone using the app on the same computer account, who could read the database file anyway. | An admin-started reset that forces a change at the next login, a delay after repeated failures, and hashing a dummy password for unknown usernames. |
| **Photos are checked by file extension and size, not by decoding them,** and a photo taken off a listing stays in the photos folder. | A renamed non-image file shows an empty frame, and unused files accumulate. | Decode each image before accepting it, and delete unreferenced files at start-up. |
| **The JavaFX screens have no automated tests.** Coverage measures the application logic; counting the screens, branch coverage is 42.6%. | The screens were checked by hand, through every portal ([screenshots][shots]). | TestFX smoke tests for each portal. |
| **The database is not encrypted,** by design: the key would have to sit on the same computer ([README §9][readme-nfr]). | Someone logged in as the same computer account can read listings and chats, but passwords are only hashes. | Rely on the operating system's disk encryption. |
| **Notifications are in-app only.** | Users see them the next time they open the app. | E-mail through the university's mail system. |
| **The interface is in English only.** Data may be in any language or script. | — | Externalise the interface's text into resource bundles. |
| **The list of residences is fixed in code.** It has no UG Halls XI to XIII, which the 2026-27 handbook lists in the Jockey Club i-Village [[4]][src-halls]. | Residents of those halls cannot choose their own hall. | Add the halls (a one-line change in `ResidenceHalls`), or read the list from a configuration file. |

## 10. Grading map

Where each task is, what checks it, and where to see it. Screens are in `controllers/<portal>/` unless they are marked `ui.`, which means a component shared by all portals. Test classes are in [`src/test/java`][tests]. The numbers in the last column link to the [screenshots][shots]. The non-functional and technical requirements are mapped to code and tests in [README §9][readme-nfr].

**Task 1: Buyer Portal (BHADAURIA, Aditya Singh)**

| Task | Screens | Service API | Tests | Screenshots |
|---|---|---|---|---|
| 1.1 Register | `BuyerRegisterController` | `AuthService.register`, `PasswordPolicy` | AuthAndAccess, AccountRules, Password | [30][s30] [31][s31] [32][s32] |
| 1.2 Log in | `BuyerLoginController` | `AuthService.login` | AuthAndAccess | [33][s33] |
| 1.3 Browse marketplace | `BrowseView`, `ui.ListingCard` | `ListingService.browse` | BuyerPortal, ListingRules, ListingAndPhotoRules | [40][s40] [41][s41] |
| 1.4 Listing details, report | `ListingDetailView`, `SellerProfileView` | `ListingService.get`, `.recordView`; `ReportService.report`; `MeetupLocation.nearestTo` | BuyerPortal, ListingAndPhotoRules, ChatAndModerationRules | [42][s42] [52][s52] [53][s53] |
| 1.5 Offer, borrow, claim; chat | `ListingDetailView`, `ui.RequestDialogs`, `ui.ChatPanel` | `RequestService.submitOffer`, `.submitBorrow`, `.submitClaim`; `ChatService` | RequestFlow, RequestRules, ChatAndPersistence, ChatAndModerationRules, EdgeCaseRules | [43][s43] [44][s44] [45][s45] [46][s46] |
| 1.6 My Deals | `MyDealsView` | `RequestService.respondToCounter`, `.withdraw`; `DealService.returnItem`, `.complete` | RequestRules, DealAndReview, EdgeCaseRules, BuyerPortal | [47][s47] [48][s48] |
| 1.7 Profile | `ui.ProfileEditor` | `UserService.updateBuyerProfile`, `.changePassword` | AccountRules | — |
| 1.8 Notifications | `ui.NotificationBoard` | `NotificationService` | TimerStatsAndNotifications | [54][s54] |
| 1.9 Deal History | `DealHistoryView` | `DealService.history` | BuyerPortal | [50][s50] [51][s51] |
| 1.10 Rate seller | `RateSellerDialog`, `SellerProfileView` | `ReviewService.submit` | DealAndReview, ChatAndModerationRules, BuyerPortal | [49][s49] |

**Task 2: Seller Portal (Chang Tik Hei)**

| Task | Screens | Service API | Tests | Screenshots |
|---|---|---|---|---|
| 2.1 Register | `SellerRegisterController` | `AuthService.register` | AuthAndAccess, AccountRules, Password | — |
| 2.2 Log in | `SellerLoginController` | `AuthService.login` | AuthAndAccess | — |
| 2.3 Create listing | `ListingEditorView`, `ui.ListingForm`, `ui.PhotoPicker` | `ListingService.create`, `.validate`; `PhotoStorage` | ListingRules, ListingAndPhotoRules | [11][s11] [11b][s11b] [12][s12] [13][s13] |
| 2.4 My Listings: modify, delete | `MyListingsView`, `ListingEditorView`, `ui.ListingRow` | `ListingService.myListings`, `.update`, `.delete` | ListingRules | [10][s10] |
| 2.5 Offers, requests and chats | `RequestsInboxView`, `ui.ChatPanel` | `RequestService.accept`, `.decline`, `.counterOffer`, `.counterBorrow`; `ChatService` | RequestFlow, RequestRules, EdgeCaseRules, ChatAndPersistence | [60][s60] [61][s61] |
| 2.6 Profile | `ui.ProfileEditor` | `UserService.updateSellerProfile`, `.changePassword` | AccountRules | — |
| 2.7 Notifications | `ui.NotificationBoard` | `NotificationService` | TimerStatsAndNotifications | [65][s65] |
| 2.8 Seller Stats | `SellerStatsView` | `StatsService.forSeller`, `ListingService.recordView` | DealAndReview, TimerStatsAndNotifications, ListingRules, StatsTitles | [62][s62] |
| 2.9 Reviews and feedback | `SellerReviewsView` | `ReviewService.reply`, `.flag` | DealAndReview, ChatAndModerationRules, EdgeCaseRules | [63][s63] [64][s64] |

**Task 3: Admin Portal (Abhijeet Chugh)**

| Task | Screens | Service API | Tests | Screenshots |
|---|---|---|---|---|
| 3.1 Log in | `AdminLoginController` | `AuthService.login` | AuthAndAccess | — |
| 3.2 Listing review and approval | `ListingReviewView` | `ListingService.pendingReview`, `.approve`, `.reject` | ListingRules | [20][s20] [21][s21] [22][s22] |
| 3.3 Manage users | `UsersView`, `UserDialogs` | `UserService.searchUsers`, `.overview`, `.adminCreateUser`, `.adminEditUser`, `.setActive`, `.deleteUser` | AdminPortal, AccountRules, EdgeCaseRules | [25][s25] [26][s26] |
| 3.4 Profile | `ui.ProfileEditor` | `UserService.updateAdminProfile`, `.changePassword` | AccountRules | — |
| 3.5 All Deals Record | `AllDealsView` | `DealService.search` | AdminPortal | [27][s27] |
| 3.6 Notifications | `ui.NotificationBoard` | `NotificationService` | TimerStatsAndNotifications | [29][s29] |
| 3.7 Manage all listings, reports | `AllListingsView`, `AdminListingEditorView`, `ListingModeration` | `ListingService.searchAll`, `.adminCreate`, `.adminUpdate`, `.remove`; `ReportService.openReports`, `.dismiss` | AdminPortal, ListingAndPhotoRules, ChatAndModerationRules, EdgeCaseRules | [23][s23] [24][s24] |
| 3.8 Seller ratings | `RatingsView` | `ReviewService.sellerSummaries`, `.search`, `.setHidden`, `.dismissFlag` | AdminPortal, ChatAndModerationRules | [28][s28] |

Test names leave out the `Test` suffix: *AuthAndAccess* is `AuthAndAccessTest`, and so on.

---

## Sources

1. HKUST Office of Mainland Affairs, [Visit HKUST][src-visit]: which bus and minibus routes stop at the main entrance and which at the southern entrance.
2. HKUST Entrepreneurship Center, [Direction to Venue][src-main]: "the Northern (main) Entrance".
3. SQLite, [SQLite Over a Network, Caveats and Considerations][src-sqlite-net].
4. HKUST Student Housing and Residential Life Office, [UG Resident Handbook 2026-27][src-halls]: UG Halls X to XIII in the Jockey Club i-Village.
5. SQLite documentation: [`BEGIN IMMEDIATE`][sqlite-tx] and [`PRAGMA data_version`][sqlite-dv].
6. Java SE 21 API: [`Stream.sorted`][java-sorted] (stable for ordered streams) and [`ReentrantLock`][java-lock] (fairness).

[readme]: ../README.md
[readme-setup]: ../README.md#1-setup-and-running
[readme-accounts]: ../README.md#2-demo-accounts
[readme-decisions]: ../README.md#6-design-decisions-and-clarifications
[readme-status]: ../README.md#7-status-by-task
[readme-tests]: ../README.md#8-testing-unit-tests-and-coverage
[readme-nfr]: ../README.md#9-non-functional-and-technical-requirements
[shots]: SCREENSHOTS.md
[javadoc]: javadoc/index.html
[surefire]: test-report/surefire-report.html
[jacoco]: coverage-report/index.html
[schema]: ../src/main/resources/db/schema.sql
[bench]: supplementary/ScaleBenchmark.java
[tests]: ../src/test/java/com/hkust/marketplace
[listing-svc]: ../src/main/java/com/hkust/marketplace/services/ListingService.java
[request-svc]: ../src/main/java/com/hkust/marketplace/services/RequestService.java
[deal-svc]: ../src/main/java/com/hkust/marketplace/services/DealService.java
[review-svc]: ../src/main/java/com/hkust/marketplace/services/ReviewService.java
[stats-svc]: ../src/main/java/com/hkust/marketplace/services/StatsService.java
[search]: ../src/main/java/com/hkust/marketplace/services/Search.java
[scheduler]: ../src/main/java/com/hkust/marketplace/services/DeadlineScheduler.java
[datastore]: ../src/main/java/com/hkust/marketplace/store/DataStore.java
[rows]: ../src/main/java/com/hkust/marketplace/store/Rows.java
[database]: ../src/main/java/com/hkust/marketplace/store/Database.java
[table]: ../src/main/java/com/hkust/marketplace/store/Table.java
[pw-policy]: ../src/main/java/com/hkust/marketplace/security/PasswordPolicy.java
[pw-hasher]: ../src/main/java/com/hkust/marketplace/security/PasswordHasher.java
[guard]: ../src/main/java/com/hkust/marketplace/security/AccessGuard.java
[session]: ../src/main/java/com/hkust/marketplace/security/Session.java
[meetup]: ../src/main/java/com/hkust/marketplace/models/MeetupLocation.java
[t-auth]: ../src/test/java/com/hkust/marketplace/services/AuthAndAccessTest.java
[t-pw]: ../src/test/java/com/hkust/marketplace/security/PasswordTest.java
[t-buyer]: ../src/test/java/com/hkust/marketplace/services/BuyerPortalTest.java
[t-flow]: ../src/test/java/com/hkust/marketplace/services/RequestFlowTest.java
[t-req]: ../src/test/java/com/hkust/marketplace/services/RequestRulesTest.java
[t-deal]: ../src/test/java/com/hkust/marketplace/services/DealAndReviewTest.java
[t-timer]: ../src/test/java/com/hkust/marketplace/services/TimerStatsAndNotificationsTest.java
[t-listing]: ../src/test/java/com/hkust/marketplace/services/ListingRulesTest.java
[t-admin]: ../src/test/java/com/hkust/marketplace/services/AdminPortalTest.java
[t-edge]: ../src/test/java/com/hkust/marketplace/services/EdgeCaseRulesTest.java
[t-two]: ../src/test/java/com/hkust/marketplace/services/TwoWindowsTest.java
[t-save]: ../src/test/java/com/hkust/marketplace/services/SaveSafetyTest.java
[t-format]: ../src/test/java/com/hkust/marketplace/store/DataStoreFormatTest.java
[s10]: screenshots/10-seller-my-listings.png
[s11]: screenshots/11-seller-create-listing.png
[s11b]: screenshots/11b-seller-create-listing-photo.png
[s12]: screenshots/12-seller-listing-submitted.png
[s13]: screenshots/13-seller-listing-pending.png
[s20]: screenshots/20-admin-listing-review.png
[s21]: screenshots/21-admin-approve.png
[s22]: screenshots/22-admin-reject-reason.png
[s23]: screenshots/23-admin-all-listings.png
[s24]: screenshots/24-admin-reports.png
[s25]: screenshots/25-admin-users.png
[s26]: screenshots/26-admin-user-details.png
[s27]: screenshots/27-admin-all-deals.png
[s28]: screenshots/28-admin-seller-ratings.png
[s29]: screenshots/29-admin-notifications.png
[s30]: screenshots/30-buyer-register-errors.png
[s31]: screenshots/31-buyer-register-filled.png
[s32]: screenshots/32-buyer-register-done.png
[s33]: screenshots/33-buyer-login-error.png
[s40]: screenshots/40-buyer-browse.png
[s41]: screenshots/41-buyer-browse-filtered.png
[s42]: screenshots/42-buyer-listing-detail.png
[s43]: screenshots/43-buyer-make-offer.png
[s44]: screenshots/44-buyer-offer-sent.png
[s45]: screenshots/45-buyer-chat.png
[s46]: screenshots/46-buyer-borrow-error.png
[s47]: screenshots/47-buyer-my-deals.png
[s48]: screenshots/48-buyer-accept-counter.png
[s49]: screenshots/49-buyer-rate-seller.png
[s50]: screenshots/50-buyer-deal-history.png
[s51]: screenshots/51-buyer-deal-details.png
[s52]: screenshots/52-buyer-report.png
[s53]: screenshots/53-buyer-report-sent.png
[s54]: screenshots/54-buyer-notifications.png
[s60]: screenshots/60-seller-offers-inbox.png
[s61]: screenshots/61-seller-counter-offer.png
[s62]: screenshots/62-seller-stats.png
[s63]: screenshots/63-seller-reviews.png
[s64]: screenshots/64-seller-reply.png
[s65]: screenshots/65-seller-notifications.png
[src-visit]: https://oma.hkust.edu.hk/visit-hkust
[src-main]: https://ec.hkust.edu.hk/node/7833
[src-sqlite-net]: https://sqlite.org/useovernet.html
[src-halls]: https://ebookshelf.hkust.edu.hk/flippingbook/G23787/18-19/
[sqlite-tx]: https://www.sqlite.org/lang_transaction.html
[sqlite-dv]: https://www.sqlite.org/pragma.html#pragma_data_version
[java-sorted]: https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/stream/Stream.html#sorted(java.util.Comparator)
[java-lock]: https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/util/concurrent/locks/ReentrantLock.html

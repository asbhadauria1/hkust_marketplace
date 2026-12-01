# HKUST Marketplace — COMP3111 Group 25

A campus marketplace for HKUST written in **Java 21 + JavaFX 21 (Maven)**. Buyers, sellers and an admin use one desktop app; all data is kept in an SQLite database on the local computer.

| Member | Task |
|---|---|
| BHADAURIA, Aditya Singh | Task 1 – Buyer Portal |
| Chang Tik Hei | Task 2 – Seller Portal (and the shared core) |
| Abhijeet Chugh | Task 3 – Admin Portal |

**For grading:**
- [Supplementary notes](docs/SUPPLEMENTARY_NOTES.md): a 10-minute tour, the WoW factors, an analysis of our algorithms, why the meet-up suggestion gives the results it does, measured performance, assumptions and limitations, and a map from each task to its screens, code, tests and screenshots.
- [Non-functional and technical requirements](#9-non-functional-and-technical-requirements): how each one is met, where it is in the code, and which tests check it.
- [Password strength rules](#3-password-strength-rules-tasks-11-21): the exact rules the code implements.
- [Data model](#data-model-the-schema): the database tables for users, listings, offers, chats, ratings and notifications, created by [`db/schema.sql`](src/main/resources/db/schema.sql).

**Activity 2 documents:**
- [Screenshots](docs/SCREENSHOTS.md): the app running, with sample inputs and outputs in every portal.
- [Unit tests and coverage](#8-testing-unit-tests-and-coverage): 147 tests, all passing, with 86.2% branch coverage of the application logic.
- [JavaDoc](docs/javadoc/index.html): every class, including each portal's screens. Open `docs/javadoc/index.html` after cloning; `./mvnw javadoc:javadoc` regenerates it in `target/site/apidocs`.

---

## 1. Setup and running

**Prerequisite:** a full **JDK 21 or newer**, as the course requires (`java -version` and `javac -version` must both report 21 or higher). The build compiles with `release 21`, so an older JDK fails with "release version 21 not supported". Maven is not needed; the project includes the Maven Wrapper.

| | macOS / Linux | Windows |
|---|---|---|
| Run the app | `./mvnw clean javafx:run` | `.\mvnw.cmd clean javafx:run` |
| Run the unit tests | `./mvnw test` | `.\mvnw.cmd test` |
| Unit tests and the coverage check | `./mvnw verify` | `.\mvnw.cmd verify` |

The first run downloads Maven and the dependencies, so it needs internet.

**IntelliJ / VS Code:** open the folder as a Maven project (VS Code: with the Extension Pack for Java), set the project JDK to 21 or newer, and run `com.hkust.marketplace.MarketplaceApp`.

### Troubleshooting

| Problem | What to do |
|---|---|
| `release version 21 not supported` | The wrapper found an older JDK. Point `JAVA_HOME` at a JDK 21+ in that terminal, e.g. macOS `export JAVA_HOME=$(/usr/libexec/java_home -v 21)` (Homebrew's JDK: `export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home`), Windows PowerShell `$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-21…"`. |
| `java` or `javac` is not recognised | Install a full JDK 21 (e.g. Temurin from adoptium.net, with "Add to PATH" ticked) and open a new terminal. A JRE alone has no `javac`. |
| `./mvnw: Permission denied` | `chmod +x mvnw`, or run `sh mvnw ...`. |
| No window opens; JavaFX or `DISPLAY` errors | The app needs a desktop session; it cannot run on a headless server or over a plain SSH connection. |
| Any other start-up error | Run `./mvnw clean javafx:run -e` and read the lines starting with `Exception in thread` or `Caused by`. |
| Old demo data after an update | Click **Reset demo data** on the welcome screen. |
| Testing from scratch, with no demo data | Click **Clear all data** on the welcome screen. Only the admin account is kept. |
| "The marketplace data could not be opened" | The app could not create or open `marketplace.db`, e.g. in a folder your account may not write to. Fix the folder's permissions, or use another folder (`-Dmarketplace.home`, below). |

### Where data is stored
- Everything is saved in `~/.hkust-marketplace/` (Windows: `C:\Users\<you>\.hkust-marketplace\`):
  - `marketplace.db` is the database: an SQLite file with every account, listing, request, deal, rating, chat and notification ([tables](#data-model-the-schema)). Any SQLite tool can open it to look at the data, e.g. `sqlite3 ~/.hkust-marketplace/marketplace.db` or DB Browser for SQLite.
  - `photos/` holds copies of listing photos; the database holds their file names.
  - `marketplace.db-journal` is there only while a change is being saved: SQLite uses it to undo a save that a crash or power cut interrupted.
  - `marketplace.db.bak` appears only if the file could not be used as the database (damaged, another program's, or another version's tables): it is set aside and the app starts with the demo data.
- On macOS and Linux the folder the app creates and every file it writes are private to your computer account (`rwx------` / `rw-------`), so other accounts on a shared computer cannot read them (section 9).
- The first start creates the database with the demo data below. A `data.bin` left by an earlier version of the app is no longer read.
- **Several windows at once** (say a buyer in one, a seller in another, started with `./mvnw javafx:run` in two terminals) share the same data. Each window acts on the latest data, so of two buyers claiming the same giveaway in two windows only the first succeeds, and no window's save overwrites another's. Open screens show the other window's changes within a tick of the deadline timer (a second in test mode).
- **Reset demo data** (link on the welcome screen) restores it.
- **Clear all data** (the link beside it) empties the marketplace so the app can be tested from scratch. It deletes every account except the admin's, every listing, request, deal, rating, chat, notification and report, and the stored photos. The admin's password goes back to `Admin@1234`, keys start again from `L1001`, and the login screens stop showing the demo credentials. Buyers and sellers then register themselves. Like a reset, it cannot be undone.
- To use another folder, add the VM option `-Dmarketplace.home=<folder>` to your IDE run configuration.

## 2. Demo accounts

| Role | Username | Password |
|---|---|---|
| Admin (seeded, no registration) | `admin@ust.hk` | `Admin@1234` |
| Buyer | `alice`, `bob` | `Password1!` |
| Seller | `charlie`, `diana` | `Password1!` |

The demo data includes:
- Live, pending and rejected listings.
- An open offer with a chat thread.
- A completed deal with a 5★ review.
- An open buyer report on a live listing (MacBook Charger) and a 1★ review that the seller flagged, so the Admin's report handling and rating moderation can be shown straight away. (Buyers file more reports with **Report listing** on a listing's page; sellers flag reviews in their portal.)
- For the demo buyer `alice`: a counter-offer from Charlie to answer in My Deals, and a returned borrowing (the camping tent) still to be rated.

If you ran the app before, click **Reset demo data** on the welcome screen to load the latest demo data. To test the system from scratch instead, click **Clear all data**: only the admin account above remains.

## 3. Password strength rules (Tasks 1.1, 2.1)

These are exactly the rules in `security/PasswordPolicy` (tested in `PasswordTest`). A password is accepted only if it has **8 to 64 characters** and contains **at least one of each**:

| Rule | What counts (the Java check used) |
|---|---|
| Uppercase letter | A–Z, and accented capitals such as É or Ü (`Character.isUpperCase`) |
| Lowercase letter | a–z, and letters such as é or ß (`Character.isLowerCase`) |
| Digit | 0–9, and the decimal digits of other scripts (`Character.isDigit`) |
| Symbol | Any character that is not a letter, a digit or whitespace: `` ! @ # $ % ^ & * ( ) _ - + = [ ] { } ; : ' " , . < > / ? \ \| ~ ` ``, and emoji |

The details:
- **Characters are Unicode characters (code points).** An emoji counts as one character, both for the length and as a symbol.
- A letter without case, such as a Chinese character, counts as a letter but satisfies neither the uppercase nor the lowercase rule.
- Spaces (and other whitespace) are allowed but are not symbols.
- Nothing else is required or forbidden. The password is used exactly as typed (not trimmed) and may contain the username.
- The rules apply whenever a password is set: registration (including an account the Admin adds) and password changes. They are not re-checked at login.
- Every unmet rule is listed in one error message, e.g. "Password is too weak. It needs a digit, a symbol (e.g. ! @ # $ %)."

| Example | Accepted? |
|---|---|
| `Password1!`, `Aa1!Aa1!` (exactly 8), `Été2026!`, `Pass word 1_` | Yes |
| `Pa1!` (4 characters), `password1!` (no uppercase), `PASSWORD1!` (no lowercase), `Password!!` (no digit), `Password12` (no symbol), `Pass word1` (a space is not a symbol) | No |

When changing a password:
- the current password must be correct;
- the new one must follow the same rules;
- it must differ from the current one;
- it must match its confirmation.

**Storage:** passwords are never stored in plain text. Each one is hashed with **PBKDF2-HMAC-SHA256** (256-bit hash), using its own random 16-byte salt and 120,000 iterations, and stored as `pbkdf2$<iterations>$<salt>$<hash>` (`security/PasswordHasher`). A login compares hashes in constant time, and a deleted account's hash is erased.

## 4. Test mode (borrowing timings)

`AppConfig.TEST_MODE` is **on by default** so that auto-return can be demonstrated:

| Setting | Test mode | Normal (`-Dmarketplace.testMode=false`) |
|---|---|---|
| Minimum borrowing period / lending duration | 5 seconds | 1 hour |
| Due-date reminder sent | 3 s before the due date | 24 h before |
| Deadline check (Timer actor) | every second | every minute |

Lending durations and borrowing periods are entered to the second (date + `HH:mm:ss`).

## 5. Architecture

```
com.hkust.marketplace
├── models/       Domain model of the class diagram (User → Buyer/Seller/Admin, Listing, Photo,
│                 DealRequest → Offer/BorrowRequest/Claim, Deal, Review, ChatThread, ChatMessage,
│                 Notification, ListingReport) and all enumerations
├── store/        DataStore (the database and the working copy of its tables, one lock, one
│                 transaction per change), Database (SQLite through JDBC), Table and Rows
│                 (records to database rows and back), PrivateFiles (files private to the
│                 account), SeedData
├── security/     PasswordHasher, PasswordPolicy, Session (issued only at login), AccessGuard
│                 (issues and checks sessions: role-based access control)
├── services/     The "API layer": AuthService, UserService, ListingService, RequestService,
│                 DealService, ChatService, NotificationService, ReviewService, ReportService,
│                 StatsService, DeadlineScheduler — reached via Services.get()
├── ui/           Shared components used by all three portals: NotificationBoard, ProfileEditor,
│                 ChatPanel, ListingForm, ListingCard (buyers' marketplace), ListingRow (the
│                 seller's and the Admin's listing lists), PhotoPicker/Gallery, DateTimeField,
│                 DurationField, RequestDialogs, Dialogs, Badges, MetricCard, EmptyState,
│                 Facts (label/value grids), Filters (search bars), Logo (the SVG logo as
│                 vector shapes) and Fit (sizing to content)
├── controllers/  One package per portal (buyer / seller / admin)
└── utils/        AppConfig, Format, SceneManager, SessionManager
```
The database schema is [`src/main/resources/db/schema.sql`](src/main/resources/db/schema.sql); the screens' layouts, styles and images are beside it in `src/main/resources`.

### Data model (the schema)
The data lives in an SQLite database, `marketplace.db`, with the tables that [`src/main/resources/db/schema.sql`](src/main/resources/db/schema.sql) creates. Records point to each other by key, and the database holds to it: every reference is a foreign key (`REFERENCES`), so a change that would leave a reference pointing to nothing is refused. The schema also states the rules each value must meet (`NOT NULL`, `UNIQUE`, `CHECK`), such as one rating per deal and 1 to 5 stars.

| Table | Key | One row holds | Points to |
|---|---|---|---|
| `users` | username, lower case (unique across all roles) | role (Buyer, Seller or Admin), full name, password hash, status (Active, Deactivated, Deleted), registration date; a buyer's residence hall; a seller's bio | — |
| `seller_meetup_locations` | seller, position | a seller's preferred meet-up locations, in order | `users` |
| `listings` | `L1001`, `L1002`… | type (Sell, Lend, Giveaway), title, description, category, condition, price (Sell), lending duration (Lend), meet-up location, status (Pending Review, Live, Rejected, Reserved, Lent, Sold, Given, Removed, Deleted), submitted and posted dates, rejection or removal reason, **view count** | `users` (seller) |
| `listing_photos` | listing, position | up to six photos per listing, in order (the first is the thumbnail): the stored file and its display order | `listings` |
| `requests` | `R1001`… | an offer (price, counter price), borrow request (period, counter period) or claim: message, status (Pending, Countered, Accepted, Declined, Cancelled), counter message, dates | `listings`, `users` (buyer) |
| `deals` | `D1001`… | type (Purchase, Borrow, Giveaway), agreed price, start, due and completion dates, status (In Progress, Completed, Returned, Auto-Returned, Cancelled), whether the due-date reminder was sent | `requests` (the accepted one; one deal per request), `listings`, `users` (buyer, seller) |
| `reviews` (ratings) | `V1001`… | stars (1–5), written review, the seller's reply, flag and its reason, hidden | `deals` (one review per deal), `listings`, `users` (buyer, seller) |
| `chat_threads` | `T1001`… | one chat per buyer per listing, start date | `listings`, `users` (buyer, seller) |
| `chat_messages` | `M1001`… | sender, text, time, read, and the request it carried when it was a formal offer | `chat_threads`, `users` (sender), `requests` |
| `notifications` | `N1001`… | recipient, category (Deals, Messages, Reminders, Listings, Reviews, Reports, Account), title, text, time, read, and the item it is about (its type and key) | `users`, and the record it is about |
| `listing_reports` | `P1001`… | reporter, reason, date, status (Open, Dismissed, Resolved); one per buyer per listing | `listings`, `users` (reporter) |
| `id_counters` | prefix (`L`, `R`…) | how many keys of that kind have been handed out | — |

- Values are stored as text and numbers: dates and times as ISO-8601 text (`2026-11-26T14:30:05`), amounts as exact decimal text (`180.00`), durations as ISO-8601 text (`PT336H` is 14 days), yes/no as 1 or 0, and choices as the name of the enumeration value (`PENDING_REVIEW`).
- Keys come from one counter per kind of record (`id_counters`), so they are never reused.
- **Nothing is ever hard-deleted.** Deleting a listing or an account is a status change (Deleted), so every key a record points to keeps existing: deals, reviews and chat history stay complete. The foreign keys make this a rule of the database too.
- The current state of a listing, request or deal is its status, and the services allow only the changes between statuses that the use cases describe (for example a Live listing becomes Reserved when an offer is accepted, then Sold when the buyer marks the deal complete).
- **How the app uses the database.** `DataStore` reads the tables into a working copy, a map per table from a record's key to the record (the model objects), and the services query it under the store lock. Each change is one transaction: when it is done, the rows it added, altered or removed are written and committed together, and rows it did not touch are not written (`store/Rows` turns records into rows and back). The working copy is read again whenever another window of the app has committed a change. A campus marketplace's data fits in memory easily, so queries stay fast without indexes to keep in step.
- `PRAGMA user_version` holds the version of the schema (`DataStore.SCHEMA_VERSION`). A database of another version is set aside rather than read, so a change to the tables should come with a new version number.

### Rules for all portals
1. **Screens call services only.** They pass `SessionManager.session()` and never change model objects directly.
2. **Every service method that changes data or reads anything private checks the caller's session** with `AccessGuard`:
   - the session must be one that `AuthService.login` issued after checking the password, and it must not have ended (logout ends it). `Session` has no public constructor and carries a random 256-bit token that only the issuing `AccessGuard` accepts, so no screen or other code can make itself a session for another account or role, such as an admin session;
   - the account must exist and be active;
   - it must have the right role (e.g. a buyer session cannot call seller or admin operations);
   - it must own the item (e.g. a seller can only change their own listings).

   This is the role-based access control "at the API layer". A user who is deactivated mid-session is rejected at their next action. A full account record (`UserService.find`) is for the Admin only; other users get a `PublicProfile` without the password hash, and never of an admin. A deal's rating (`ReviewService.forDeal`) is for that deal's buyer, its seller (unless hidden) and the Admin. Only public information needs no session: display names, listing titles, visible reviews and average ratings.
3. **Errors reach the user as messages.** Business-rule failures throw `ServiceException` (or `ValidationException`, which lists every problem). Its message is meant for the user; `ui.Dialogs.attempt(...)` shows it.
   - A form in a dialog (offer, borrow request, counter-offer, rating) stays open when the service rejects a value, with the reason under the fields, so nothing has to be typed again (`ui.Dialogs.submit`). A refusal with nothing to correct (say, the listing was just taken) closes the form and is shown as a message.
4. **All changes run under one store lock** (`DataStore.write`) and re-check state inside it. So concurrent actions are handled safely. For example, when two buyers (or eight) claim the same giveaway at the same moment, only the first claim succeeds; the others are told the item is no longer available. And when a seller accepts two offers on one listing at the same moment, one deal is made and the other offer is declined (see `RequestFlowTest`).
   - The same holds across **several windows of the app**: each change is a database transaction that starts with `BEGIN IMMEDIATE`, which waits while another window is saving and keeps the others from saving until it is committed, and first reads the tables again if another window saved since (`PRAGMA data_version`). Every read also starts from the latest saved data (see `TwoWindowsTest`).
   - Changes are **all or nothing**. If a change fails part-way, or the database refuses it (a broken reference, a full disk), nothing is committed and the store goes back to exactly how it was. A failed save reaches the user as a message (see `SaveSafetyTest`). A change made inside another (a formal offer sent from the chat, say) is saved or undone together with it, and a change that changes nothing writes nothing.
5. **The deadline timer** (`DeadlineScheduler`, UC-B12) runs in the background. It sends due-date reminders, auto-returns expired borrowings, closes borrow requests that can no longer lead to a deal, and picks up what other windows saved. Open screens refresh automatically.
   - Each screen is built once per visit, and a refresh only re-reads its data. So a refresh never wipes what the user is typing or the filters they chose.
6. **Sizes come from content, not fixed pixels.**
   - The window opens at a share of the screen; its minimum size is the current screen's own minimum.
   - Text fields fit their prompts; drop-downs fit their longest option; table columns fit their widest value (`ui.Fit`); dialogs fit their content, up to most of the screen.
   - The remaining design sizes (sidebar, cards, photo frames, logo) are in `styles.css` in `em`, so they follow the font size.
   - Photos are decoded at the size of their frame.
7. **The logo is `images/hkust_logo.svg`**, drawn as vector shapes by `ui.Logo`, so it is sharp at any size. On navy backgrounds (sidebars, welcome screen) its navy parts are drawn white (`.logo-on-dark`).
8. **Demo credentials shown on the login screens come from `SeedData`**, so they cannot go out of date. The buyer and seller ones are shown only while those demo accounts exist, so not after **Clear all data**.

## 6. Design decisions and clarifications

Where sources disagreed, the project requirements were followed; the TA's answers recorded in the design document were used where the requirements were silent.

- **Seller deletes a listing → soft delete** (status `DELETED`, an addition to the UML enumeration).
  - The listing disappears from My Listings and the marketplace.
  - Its deals and **chat history are kept and stay searchable**, as the requirements demand.
  - Open requests are cancelled and the buyers notified.
- **Editing a listing:**
  - A listing that is Reserved, Lent, Sold or Given cannot be edited or deleted.
  - Editing any other listing asks for confirmation, sends it back to *Pending Review*, cancels its open requests and notifies those buyers.
  - Admin edits do not need review.
- **Giveaway claims: one action, then the seller's approval.** The TA accepted either first come, first served or seller approval; we chose seller approval, so claims sit with offers and borrow requests in the seller's Offer / Request Management screen (Task 2.5). The buyer claims with one action, as Task 1.5 asks: there is no confirmation step. While a claim is pending the item shows *Claim Pending* and no one else can claim it, so the first claim wins. A declined claim makes the item available again.
- **Counter-offers:**
  - A counter-offer is a different price (Sell) or a different borrowing period (Lend); one equal to what the buyer asked for is refused, since the seller can simply accept. Claims can only be accepted or declined.
  - The buyer accepts or declines a counter-offer in My Deals.
  - Accepting any request declines the other open requests on that listing.
- **Withdrawing:** a buyer can withdraw a request the seller has not answered yet (My Deals). The seller is told; a withdrawn claim makes the giveaway available again.
- **Borrowing periods:**
  - A borrowing must start within 30 days (`AppConfig.MAX_START_AHEAD`), since an accepted borrowing makes the listing *Lent* at once.
  - A borrow request can be accepted only until its start (with a minute's grace for a start entered as *Now*), so the deal keeps the period the buyer asked for. After that the seller counters with a new period or declines.
  - The timer closes the borrow requests that can no longer lead to a deal: an unanswered one once its period has ended, and a counter-offer once its period has started. Both sides are notified.
  - If the Admin shortens a listing's lending duration, a request longer than the new limit can no longer be accepted.
- **Listing status on acceptance:**
  - Accepting an offer or claim sets the listing to *Reserved*; accepting a borrow request sets it to *Lent*.
  - A borrowing may be accepted for a later start. The listing is *Lent* from then on, but the buyer can return the item only once the borrowing period has started, so a deal is never returned before it began. Its "due soon" reminder is sent only once it has started.
  - When the buyer marks the deal complete, the listing becomes *Sold* or *Given*.
  - A returned (or auto-returned) item goes back to *Live*.
- **Ratings:** a buyer can rate the seller once per finished deal (completed, returned or auto-returned). A seller can reply once and flag a review once (also once the Admin has decided on the flag). Hidden reviews do not count towards the average.
- **Deleting a user (Admin) is a soft delete:**
  - The account is marked Deleted, and its name, password and other personal details are erased. The username stays reserved.
  - A seller's listings are removed, open requests cancelled and open reports on those listings resolved.
  - Completed deals, reviews and chats are kept and shown as from "Deleted user".
  - Users with a deal in progress must be deactivated instead.
- **Deactivated users:**
  - They cannot log in.
  - A deactivated buyer's open requests are cancelled and the sellers notified, since the buyer can no longer follow them up (a pending claim would otherwise keep a giveaway from everyone else). A request from an inactive buyer cannot be accepted or countered, only declined.
  - A deactivated seller's listings are hidden (the Admin sees them as *Hidden: seller inactive*), and the open requests on them are cancelled and the buyers notified, since the seller can no longer answer them (a pending claim would otherwise keep the giveaway locked). Deals in progress continue, and their buyers can still open the listing from My Deals and Deal History.
  - Chats with them become read-only.
- **Login errors** do not reveal whether the username or the password was wrong. The "wrong portal" message appears only after the password is verified.
- **Passwords are hashed with PBKDF2-HMAC-SHA256, not BCrypt** (section 3). The skeleton's notes suggest BCrypt, which reads only the first 72 bytes of a password; PBKDF2 is built into Java and uses all of it, and the rules allow up to 64 characters of any script. The TA confirmed this is fine.
- **System-wide announcements are left out**, as agreed with the TA.
- **Favourites, bookmarks and following are left out.** The TA confirmed they are for H-track groups only, and the Non-H task page no longer lists them.
- **Meet-up suggestion (Task 1.4):** a buyer living in a hall is pointed to Student Halls, one living off campus to North Bus Station (the campus entrance). No suggestion is shown if no residence was given.

### Buyer Portal (Task 1)
Screens are in `controllers/buyer/`, one class per screen (`BrowseView`, `ListingDetailView`, `SellerProfileView`, `MyDealsView`, `DealHistoryView`, `RateSellerDialog`); `BuyerDashboardController` switches between them. A page opened from another (a listing, a seller's profile) has a **Back** button to where the buyer came from, which keeps its filters.

- **Register and log in (1.1, 1.2):** as before, with the shared password rules.
- **Browse Marketplace (1.3):** cards with every field the task lists. Search the title or description, filter by category, type, condition and price range, and sort by newest or price (Lend and Giveaway listings come last when sorting by price). The list follows as you type. A price range shows Sell listings only. The screen says when there are no listings, when nothing matches (the criteria are kept), and why a price range is invalid (a negative price, or a minimum above the maximum). Click a card to open the listing.
- **Listing details (1.4):** all photos, every field, the full description, the seller (a link to their profile) with their average rating and reviews (hidden ones left out), the availability, and a meet-up point suggested from the buyer's residence.
  - The action button (**Make Offer / Request To Borrow / Claim**) is enabled only while the listing is available. **Chat** opens the thread with the seller.
  - **Report listing** needs a reason (the button stays disabled until one is written) and works once per buyer; a second press says it was already reported.
  - A note says when the buyer already has an open request or a deal in progress on it (with a link to My Deals), or once had the item in a finished deal (with a link to Deal History). A listing that was deleted, removed or sent back to review is reported as no longer available, and so is an inactive seller's listing, unless the buyer has a deal on it (in progress or finished).
  - Each opening of the page counts one view for the seller's stats.
- **Requests (1.5):** an offer (price and message, starting from the asking price), a borrow request (start and end to the second, starting within 30 days, and a message) or a claim, made with one action (Task 1.5) and then approved or declined by the seller. An already-open request is reported before the form opens. The same forms are used for formal offers in the chat.
- **My Deals (1.6):** open requests, deals in progress, past deals, and declined or cancelled requests, each with the item, seller, type, status and (for a borrowing) due date. Each item shows only the actions that apply:
  - **Withdraw** a request the seller has not answered yet (confirmed);
  - **Accept / Decline counter-offer** (confirmed; the sidebar counts the counter-offers waiting);
  - **Return item** for a borrowing, from the start of its borrowing period until its due date (the timer returns it automatically at the due date); before the start, My Deals shows when the borrowing starts, and pressing Return says so;
  - **Mark as complete** for a purchase or claim, after which the buyer is asked to rate the seller (Task 1.6);
  - **Rate seller** on a past deal not rated yet, and **View listing** and **Chat** on every item.
- **Manage Profile (1.7):** the shared profile form (full name, residence hall, password).
- **Notification board (1.8):** clicking a notification opens its item: a request or deal in My Deals (outlined in gold), a chat message in its thread, a listing on its page, a seller's reply or a moderation decision in Deal History with the deal's details, an account change in the profile. If the item no longer exists, the buyer is told so.
- **Deal History (1.9):** a table of finished deals (item, seller, deal date, Bought / Borrowed / Received, outcome, price, your rating), newest first. Filters: item title, category, seller (name or username) and a date range on the deal date (both ends included); an invalid range or no match is reported. **View deal** shows the details with the rating given and the seller's reply.
- **Rate Seller (1.10):** 1–5 stars and a written review (required, up to 1000 characters) for a finished deal, once per deal. A missing star rating or review is shown in the form, which stays open; an already-rated deal shows its rating; a cancelled rating can be given later from Deal History.
- **Seller profile:** opened from the seller's name on a listing's page. It shows the bio, preferred meet-up locations, member since, the average rating and reviews (Task 1.10 shows them "on their profile and on each of their listing detail pages") and the seller's listings.

### Admin Portal (Task 3)
Screens are in `controllers/admin/`, one class per screen (`ListingReviewView`, `AllListingsView`, `AdminListingEditorView`, `UsersView`, `AllDealsView`, `RatingsView`); `AdminDashboardController` only switches between them. Every action goes through the services, which check the admin session.

- **Listing Review & Approval (3.2):** pending listings, oldest first. Approving is confirmed. Rejecting needs a written reason (the confirm button stays disabled until one is typed, up to 300 characters); the reason is stored with the listing and sent to the seller.
- **Manage All Users (3.3):** search by username or name, filter by role and status. **View** shows the profile, listings, deals and ratings; **Edit** changes the full name (plus residence for a buyer, or bio and meet-up locations for a seller) and notifies the user; **Deactivate / Reactivate** and **Delete** are confirmed. The delete warning lists what will happen (listings removed, open requests cancelled, history kept as "Deleted user"). A user with a deal in progress cannot be deleted; the dialog offers to deactivate them instead.
- **My Profile (3.4):** full name and password, with the same rules as the other portals.
- **All Deals Record (3.5):** a sortable table of every deal. Filters: item title, type (Sold / Lent / Given), status, buyer, seller and a date range. The date range applies to the **start date** (when the request was accepted) and includes both ends; a start date after the end date is reported as invalid. Double-click a deal for its details: listing, agreed price or borrowing period, request and rating.
- **Notification board (3.6):** clicking a notification opens its item, outlined in gold: a new submission in Listing Review, a reported listing in Manage All Listings (with its reports open), a flagged rating in Seller Ratings, an account change in Manage All Users. If the item no longer exists, the admin is told so.
- **Manage All Listings (3.7):**
  - Every listing, whatever its status, with its seller and open-report count. Filters: keyword (title, description or seller), status, type, "reported only".
  - **Add** posts a listing for an *active* seller with the seller's listing form. It goes live at once, without review, and the seller is notified.
  - **Edit** keeps the listing's status and notifies the seller. Changing the type cancels its open requests. Once the listing has had a deal (a returned borrowing included), the type can no longer be changed.
  - **Remove** needs a reason. It cancels open requests and any deal in progress (Reserved, or a borrowing that has not started yet), and notifies only the seller and the buyers concerned. It also resolves open reports. While a borrowing is under way, a Lent listing can be removed only after the item is returned.
  - **Reports** shows each report with its reporter and reason. The admin either dismisses them (the listing stays) or removes the listing.
- **Seller Ratings Overview (3.8):** a per-seller table (average over visible ratings, number visible, hidden and flagged), then every rating with filters for user (buyer or seller), score, date range and "flagged only".
  - **Hide** takes the rating out of the seller's average and out of other users' view, and resolves any flag. **Unhide** restores it. The confirmation shows how the average changes.
  - **Keep visible (dismiss flag)** clears a seller's flag on a rating the admin finds acceptable, and tells the seller. This is our addition: the design only had Hide and Unhide, which left an acceptable flagged rating flagged forever.

### Known issues from the shared core (PR #1) — fixed
The merge of PR #1 listed 10 known issues; all are fixed, plus one found later:
1. **Save failures** are reported as a message, and the change is undone (all-or-nothing writes, above). Photo copy failures are reported too.
2. **A price of "."** no longer breaks the price boxes. The listing form says the price must be a number; the offer/counter dialogs keep OK disabled and show a hint.
3. **Stats bar chart:** it lies on its side, and each listing has its own row labelled with its full title. Repeated titles get " (2)", " (3)"…; the chart grows with the number of listings.
4. **A chat opened from a request** appears in the seller's chat list even before anyone writes.
5. **A notification about a deleted listing** says the item is no longer available.
6. **Locked listings** (Reserved, Lent, Sold, Given, Removed) say why when Edit or Delete is clicked.
7. **"Username already taken"** is reported together with every other registration problem.
8. **The wrong-portal message** reads "This is an admin account".
9. **The top-bar name** updates as soon as the profile is saved.
10. **The profile and password forms** have Cancel buttons that put back the saved values.
11. **A refresh by the deadline timer no longer wipes forms or filters** (e.g. Create New Listing while a demo borrowing is running).

### Edge cases fixed after review (25 Nov 2026)
A review of the logic against the project requirements found these cases, now fixed and tested in `EdgeCaseRulesTest` and `TwoWindowsTest`:
1. **Two windows of the app** on one data folder no longer overwrite each other's saves. Of two buyers claiming a giveaway in two windows, only the first succeeds (before, both were told their claim was sent and one was lost).
2. **Account records and ratings need the right session:** an account lookup without a login used to return any account, the admin's included; a deal's rating was returned to anyone, hidden ones included.
3. **A borrow request the seller did not answer in time** used to stay open for ever and keep the buyer from asking again. The timer now closes it, and buyers can withdraw requests.
4. **A borrow request accepted after its start** used to get a later due date than the one asked for. It can now be accepted only until its start; after that the seller counters.
5. **A deactivated buyer's requests** could still be accepted, reserving an item for someone who could not log in. They are now cancelled at deactivation.
6. **A borrowing starting years ahead** made its listing Lent, with no way to return or remove it. Borrowings now start within 30 days, and the Admin can remove a Lent listing whose borrowing has not started.
7. **Flagging a review once** now holds after the Admin's decision too; **a listing's type** stays fixed after any deal, a returned borrowing included; **open reports** are resolved when a listing goes with its seller's account or the seller deletes it; **a shortened lending duration** applies to requests already made.
8. **Smaller ones:** Reset demo data, marking notifications read and counting a listing view now report a failed save; the "due soon" reminder waits until a borrowing has started; a counter-offer must differ from the request; the Admin sees an inactive seller's listing as hidden; the buyer registration form can clear the residence again; the seller's open chat keeps a reply being typed when the screen refreshes.
9. **The demo photos** are copied into the `photos` folder beside the data file being seeded. Before, every seeding (each unit-test run included) copied about 5 MB of images into `~/.hkust-marketplace`, even when that was not the folder in use.

### Changes for the non-functional and technical requirements (25 Nov 2026)
A check of the code against the non-functional and technical requirements (section 9) found these gaps, now fixed and tested:
1. **Sessions could be forged.** `Session` was a public record, so any code could build an admin session without the password and pass every role check. Sessions are now issued only by `AuthService.login`, carry a random 256-bit token, are accepted only by the `AccessGuard` that issued them, and end at logout (`AuthAndAccessTest`).
2. **View counts** went up for any listing key, even one the buyer could not open. Now only a buyer opening a listing they may see counts (`ListingRulesTest`).
3. **Stored data:** `data.bin` was written with the default permissions, which on most systems let other accounts on the computer read it, and it was read back without limiting which classes it could contain. The files are now private to the account, each save is flushed to the disk before it replaces the data file, and only the model's classes are read back (`DataStoreFormatTest`).
4. **Password length counted UTF-16 units**, so an emoji counted as two characters. The rules now count characters, exactly as section 3 says (`PasswordTest`).
5. **Listing cards:** the seller's My Listings and the Admin's Manage All Listings each built their own copy of the same card. Both now use the shared `ui.ListingRow`, so a listing looks the same in both portals: a rejection reason is red in both, and the Admin also sees the meet-up location.
6. **Concurrency tests** now also cover eight buyers claiming one giveaway at once and a seller accepting two offers at once (`RequestFlowTest`).

### The database (26 Nov 2026)
The skeleton's next steps for the backend ask for the data to be kept in a database, and the TA confirmed that one is required (local or online). The data, until then a serialised file (`data.bin`, which the entries above refer to), is now in an SQLite database:
1. **`marketplace.db`**, an SQLite file in the data folder, with the tables of [`db/schema.sql`](src/main/resources/db/schema.sql): primary keys, foreign keys the database enforces, and `NOT NULL` / `UNIQUE` / `CHECK` rules (see [Data model](#data-model-the-schema)). SQLite is embedded: the `sqlite-jdbc` driver bundles it for Windows, macOS and Linux, so nothing has to be installed or started beside the app.
2. **Each change is one transaction** that writes only the rows it changed. Windows of the app coordinate through the database's own locking (`BEGIN IMMEDIATE`) instead of a lock file.
3. **No Java objects are read from disk any more:** the database holds text and numbers, which `store/Rows` turns back into the model, and every value reaches SQLite as a bound parameter, so text a user types is never run as SQL. The model classes are no longer `Serializable`.
4. **A file that is not a marketplace database** of this version (damaged, another program's, another version's tables, or holding a value the app cannot read) is set aside as `marketplace.db.bak`, at start-up or while the app runs; the app goes on with the demo data or with the window's own data. A database deleted while the app runs is written again.
5. The services and screens are unchanged: they read and change the same records as before.
6. Tests: `DataStoreFormatTest` (every kind of record read back exactly; the tables, references and rules; text that looks like SQL; files that are not a marketplace database; private files), `TwoWindowsTest` (a database damaged or deleted while the app runs) and `SaveSafetyTest` (a change the database refuses).

### Clear all data (26 Nov 2026)
The TA asked for the database to be cleared before the demo, so that the system can be tested from scratch. The first start and **Reset demo data** both load the demo data, so the welcome screen now also has **Clear all data**:
1. It keeps only the admin account, with its seeded password (`SeedData.populateAdminOnly`). The admin has no registration screen, so without that account no listing could be approved.
2. It is one transaction, like every change (`DataStore.resetToEmpty`). The stored photos are deleted once it is saved, since nothing refers to them any more (`Services.clearAllData`).
3. The buyer and seller login screens show the demo credentials only while those demo accounts exist (`Services.hasDemoAccount`). That method answers for the demo accounts only, so it cannot be used to find out whether some other username exists.
4. Tests: `ClearAllDataTest` (only the admin is left, the photos go, and every portal's queries work on the empty marketplace through a first registration, listing, review, sale and rating, all still there after a restart) and `DataStoreFormatTest` (the database holds the admin's row and nothing else).
5. Found while running every screen on an empty marketplace: with small counts, the Seller Stats chart's count axis lost all its labels except 0. The axis places its ticks by adding up steps such as 0.1, so 1 arrived as 0.9999…, which the whole-number check rejected. It now allows for that rounding, and the request counts read "1 claim" rather than "1 claims".

### Input limits
| Field | Rule |
|---|---|
| Username | 3–30 characters: letters, digits and `. _ @ -`; unique across all roles (case-insensitive) |
| Full name | required, ≤ 50 characters |
| Title / description | required, ≤ 80 / ≤ 1000 characters |
| Bio | optional, ≤ 300 characters |
| Price, offer, counter price | HK$ > 0 and ≤ 1,000,000, at most 2 decimal places |
| Lending duration | 5 s (test mode) to 365 days |
| Borrowing period | starts now or later, at most 30 days ahead; 5 s (test mode) up to the listing's lending duration |
| Photos | up to 6 JPG/PNG files, ≤ 5 MB each; the first is the thumbnail |
| Chat message / review | ≤ 1000 characters; review reply ≤ 500; reasons ≤ 300 |

## 7. Status by task

- **Done:**
  - Task 1 (Buyer Portal, 1.1–1.10): see "Buyer Portal (Task 1)" above.
  - Task 2 (Seller Portal, 2.1–2.9).
  - Task 3 (Admin Portal, 3.1–3.8): see "Admin Portal (Task 3)" above.
  - The shared core: models, store, security, services and UI components.

**Tests:** 147 unit tests, all passing, with 86.2% branch coverage of the application logic. See section 8.

## 8. Testing: unit tests and coverage

The reports of the latest run (26 Nov 2026) are kept in the repository, and the figures below are from that run. GitHub shows HTML files as source code, so open them in a browser after cloning.

| Report | File | What it shows |
|---|---|---|
| Test report (Maven Surefire) | [`docs/test-report/surefire-report.html`](docs/test-report/surefire-report.html) | Every test class and test with its result and time |
| Coverage report (JaCoCo) | [`docs/coverage-report/index.html`](docs/coverage-report/index.html) | Instruction, branch, line and method coverage by package and class, and each source file with its covered and missed lines and branches marked |

`./mvnw test` runs the unit tests and writes both reports again, to `target/site/surefire-report.html` and `target/site/jacoco/index.html`. `./mvnw verify` does the same, then fails the build if branch coverage is below 66%, a margin over the 65% that Activity 2 asks for. `target/` is build output, deleted by `./mvnw clean`, so it is not in the repository. To update the copies in `docs/`, run `./mvnw clean verify`, then replace `docs/coverage-report` with `target/site/jacoco`, and the contents of `docs/test-report` with `target/site/surefire-report.html` and the `css` and `images` folders beside it.

### Unit tests: 147 tests, all passing (100%)

| Test class | Tests | What it checks |
|---|---|---|
| `AuthAndAccessTest` | 15 | Registration and login, password hashing and changes, role-based access control in the service layer, sessions that cannot be forged and that end at logout (Tasks 1.1, 1.2, 2.1, 2.2, 3.1) |
| `AccountRulesTest` | 5 | Every registration field, login edge cases, new passwords, profile details, deleting accounts with open requests (Tasks 1.7, 2.6, 3.3, 3.4) |
| `PasswordTest` | 4 | The password strength rules exactly as section 3 states them (length in characters, letters and digits of any script, symbols and whitespace), and salted hashing |
| `BuyerPortalTest` | 8 | Browse filters and price-range messages, deal history filters, one report per buyer, seller profiles, no return before a borrowing starts, a buyer's own reviews, meet-up suggestions (Task 1) |
| `RequestFlowTest` | 9 | Offers, borrow requests, claims, counter-offers, and concurrent actions: two and eight buyers claiming one giveaway at once, a seller accepting two offers at once (Tasks 1.5, 2.5) |
| `RequestRulesTest` | 7 | Listing type and seller checks, who may see a request, borrowing counter-offers, declined and late answers (Tasks 1.5, 1.6, 2.5) |
| `DealAndReviewTest` | 4 | Reminders and auto-return, returns and completion, reviews, seller stats (Tasks 1.6, 1.10, 2.8, 2.9) |
| `TimerStatsAndNotificationsTest` | 4 | Notification boards, per-listing stats, the background timer (UC-B12), opening the app's data (Tasks 1.8, 2.7, 2.8, 3.6) |
| `ListingRulesTest` | 10 | Listing form rules, review, editing and deleting, browsing, view counts (each opening by a buyer of a listing they may see) (Tasks 1.3, 2.3, 2.4, 2.8, 3.2) |
| `ListingAndPhotoRulesTest` | 7 | Every form field, photo checks and storage (private to the account), who can see a listing, availability text, the Admin's edits (Tasks 1.3, 1.4, 2.3, 3.7) |
| `ChatAndPersistenceTest` | 5 | Shared, searchable chat threads, chats linked to requests, saving across a restart (Tasks 1.5, 2.5) |
| `ChatAndModerationRulesTest` | 4 | Closed chats, chat search, rating rules and moderation, listing reports (Tasks 1.4, 1.5, 1.10, 2.9, 3.7, 3.8) |
| `AdminPortalTest` | 14 | Admin-only access, listing search, add / edit / remove, report handling, users, the deals record, rating moderation (Task 3) |
| `EdgeCaseRulesTest` | 16 | When a borrow request can be accepted and when it expires, withdrawing, deactivated buyers and sellers, the 30-day start limit and removing a Lent listing, flagging once, who may see a rating or an account, the Admin's edits, reports on deleted listings, reminders, counter-offers (Tasks 1.5, 1.6, 2.5, 2.9, 3.3, 3.7) |
| `TwoWindowsTest` | 6 | Two windows of the app on one database: only the first claim succeeds, no save is lost, unchanged data is not saved, a nested change is saved or undone as one, a database damaged or deleted while the app runs |
| `SaveSafetyTest` | 3 | All-or-nothing saving when a change fails part-way or the database refuses it |
| `DataStoreFormatTest` | 15 | The database: every kind of record read back exactly as saved; the tables, and the references and rules the database enforces (a broken reference, an empty title, a 6★ rating refused); text that looks like SQL saved as text; another program's database, another version's and one holding an unreadable value set aside; a folder the app may not write to; demo photos only beside the database; Reset demo data; Clear all data (only the admin's row is left, with the seeded password); files private to the account |
| `ClearAllDataTest` | 2 | Clear all data: only the admin account is left, the stored photos are deleted and the login screens stop showing the demo credentials; every portal's queries work on the empty marketplace, through a first registration, listing, review, sale and rating, all still there after a restart |
| `FormatAndSessionTest` | 7 | Money, date and duration formats, the data folder setting, the logged-in session (logging in again or out ends the old one in the services too) |
| `AmountTest`, `StatsTitlesTest` | 2 | Price input; chart rows for listings with the same title |

### Coverage: 86.2% of branches in the application logic

| Package | Branches covered | Lines covered |
|---|---|---|
| `services` (all business rules) | 801 / 915 (87.5%) | 1,359 / 1,392 (97.6%) |
| `store` (the database) | 184 / 229 (80.3%) | 733 / 767 (95.6%) |
| `security` | 40 / 46 (87.0%) | 73 / 78 (93.6%) |
| `models` | 38 / 47 (80.9%) | 309 / 320 (96.6%) |
| `utils` | 47 / 51 (92.2%) | 51 / 52 (98.1%) |
| **Total** | **1,110 / 1,288 (86.2%)** | **2,525 / 2,609 (96.8%)** |

The coverage report rounds percentages down, so it shows 86% for the total (1,110 / 1,288 is 86.18%); the table rounds to the nearest tenth.

Coverage is measured on the application logic. The JavaFX screens (`controllers`, `ui`, `MarketplaceApp` and `utils.SceneManager`) are left out because they need a running UI toolkit, and every rule they rely on lives in the services, which the tests cover. Counting the screens too, branch coverage is 42.8% (1,118 / 2,612 branches). The screens were checked by running the app through every portal's screens and dialogs.

## 9. Non-functional and technical requirements

How each requirement is met, where it is in the code, and which tests check it.

### User-friendly interface
- Each portal has a sidebar of its screens, with counts of what needs attention (unread notifications, counter-offers waiting).
- Forms list every problem at once, next to the fields. A dialog (offer, borrow request, counter-offer, rating) stays open with the reason when the service refuses a value, so nothing has to be typed again.
- Actions with lasting effects (delete, remove, reject, deactivate, accept) are confirmed, and the confirmation says what will happen.
- Empty lists say why they are empty and what to do next. Filters say when nothing matches, and keep their criteria.
- A notification opens the item it is about, outlined.
- Screens refresh by themselves (deadline timer, other windows) without wiping what is being typed or the filters chosen.
- Sizes follow the content and the font size (section 5, rule 6).
- Every portal is shown in [the screenshots](docs/SCREENSHOTS.md).

### Consistent interface and interaction pattern across user types
The three portals share one stylesheet (`css/styles.css`) and the components in `ui/`:

| Shared component | What it is | Used by |
|---|---|---|
| Cards: `ListingCard`, `ListingRow`, `Ui.card` | A listing on the buyers' marketplace and a seller's profile (`ListingCard`); a listing in the seller's My Listings and the Admin's Manage All Listings (`ListingRow`); every other card, such as requests, reviews, ratings and reports (`Ui.card`) | Buyer, Seller, Admin |
| Chat: `ChatPanel` | A chat thread: the full history, search, reply box and formal offers | Buyer, Seller (the Admin has no chats) |
| Notifications: `NotificationBoard` | The notification board: categories, unread marks, opening the related item | Buyer, Seller, Admin |
| Profile editing: `ProfileEditor` | Personal details and password change, with the same rules | Buyer, Seller, Admin |
| Others | `Dialogs` (confirmations, reasons, errors), `Badges` (status colours), `EmptyState`, `Filters` (search bars), `Facts` (label/value grids), `PhotoView` and `PhotoGallery`, `RequestDialogs` (the offer and borrowing-period forms, used by buyers and for sellers' counter-offers), `ListingForm` (the listing editor of sellers and the Admin) | All portals that have the feature |

### Data securely stored
| What | How | Where | Tests |
|---|---|---|---|
| Users' credentials | Only a salted PBKDF2-HMAC-SHA256 hash of each password is stored, never the password (section 3). A deleted account's hash is erased, and login errors never say whether the username or the password was wrong. | `security/PasswordHasher`, `services/AuthService` | `PasswordTest`, `AuthAndAccessTest` |
| Who may read or change listings and other data | Only the services read or change data, and they check the caller's session, role and ownership (below): a seller can change only their own listings, a buyer only their own requests and deals. Listings are never hard-deleted, so the deals, chats and reviews about them stay complete. | `security/AccessGuard`, `services/*` | `AuthAndAccessTest`, `AdminPortalTest`, `RequestRulesTest` |
| The database and photos on disk | Private to the computer account that runs the app: on macOS and Linux the folders it creates are `rwx------` and its files `rw-------` (SQLite gives its journal the database file's permissions), so other accounts on a shared computer cannot read them. A database file made readable by others is made private again at the next start. (On Windows the user's profile folder already keeps other accounts out.) | `store/PrivateFiles`, `store/DataStore` | `DataStoreFormatTest`, `ListingAndPhotoRulesTest` |
| Saving | All or nothing: each change is one database transaction, committed whole or not at all, and a change that fails or that the database refuses is undone. SQLite's journal means a crash or power cut in the middle of a save never leaves a half-written database. The database itself refuses rows that break its rules (a reference to nothing, a missing value, a rating outside 1–5). | `store/DataStore`, `db/schema.sql` | `SaveSafetyTest`, `TwoWindowsTest`, `DataStoreFormatTest` |
| Reading the data back | The database holds only text and numbers, turned back into the model by `store/Rows`; no Java objects are read from disk, so a tampered file cannot make the app create objects of its choosing (a deserialisation attack). Every value reaches SQLite as a bound parameter, so text a user types is never run as SQL. A file that is not a marketplace database of this version, or holds a value the app cannot read, is set aside as `marketplace.db.bak`. | `store/Rows`, `store/Database` | `DataStoreFormatTest` |

The database is not encrypted: the key would have to be kept on the same computer, readable by the same account, so it would add little to the private file permissions. The only secrets, the passwords, are hashed.

### Best coding practices (readability and maintainability)
- Layers with one job each: `models` (data), `store` (the database and locking), `security`, `services` (every business rule: the app's API), `ui` (shared components) and `controllers` (one class per screen). Screens call services only.
- Each rule is in one place: input checks in `Validate` and `ListingService.validate`, access checks in `AccessGuard`, the password rules in `PasswordPolicy`, limits in `AppConfig`.
- Every class has JavaDoc ([docs/javadoc](docs/javadoc/index.html)), and comments explain the reasons behind the rules.
- 147 unit tests; `./mvnw verify` fails the build if branch coverage drops below 66%.

### Data structures and database schema
An SQLite database, `marketplace.db`, with twelve tables (users, seller meet-up locations, listings, listing photos, requests, deals, reviews, chat threads, chat messages, notifications, listing reports, key counters): each with a primary key, linked by foreign keys the database enforces, with `NOT NULL`, `UNIQUE` and `CHECK` rules. The schema is [`src/main/resources/db/schema.sql`](src/main/resources/db/schema.sql); see [Data model](#data-model-the-schema) in section 5.

### Role-based access control at the API layer
- The services are the app's API. Screens never touch the store.
- Every service method that changes data or reads anything private starts with `AccessGuard.require(session, allowed roles…)`, which refuses the call unless:
  - the session was issued by `AuthService.login` after checking the password, and has not ended (logout);
  - its account still exists and is active (an account deactivated mid-session is refused at its next action);
  - its role is one the operation allows.

  Ownership is checked next: a seller's own listing, a buyer's own request or deal, a chat's two participants.
- So a buyer session calling a seller or admin operation is refused, whatever the screens show. Nor can a session be made up: `Session` has no public constructor, and each one carries a random 256-bit token that only the issuing `AccessGuard` accepts.
- Only public information needs no session: display names, listing titles, visible reviews and average ratings.
- Tests: `AuthAndAccessTest` (buyer sessions refused by seller and admin operations; forged and ended sessions refused; deactivation mid-session), `AdminPortalTest` (admin operations refused to buyers and sellers), `RequestRulesTest` and `EdgeCaseRulesTest` (who may see a request, a rating or an account).

### Listing view counts
- `ListingService.recordView` adds one view each time a buyer opens a listing's detail page (`ListingDetailView`). Refreshing the open page does not count again.
- Only buyers' views count, and only of listings they may open: a seller or the Admin looking at a listing does not change its statistics.
- The count is shown in the seller's statistics (Task 2.8), on My Listings and on the Admin's listing screens.
- Tests: `ListingRulesTest`.

### Chat history retained and searchable
- Messages are never deleted. Deleting a listing or an account is a soft delete, and a chat that is closed (its listing removed, or the other user inactive) stays readable and searchable.
- Search within a thread (buyers and sellers, in `ChatPanel`) and across all of a seller's chats (Offers / Requests → Chats). The search is not case-sensitive, and matches are shown in time order (`ChatService.search`).
- Tests: `ChatAndPersistenceTest`, `ChatAndModerationRulesTest`.

### Concurrent actions
- Every read and change runs under one fair lock (`DataStore.read` / `write`), and every change is a database transaction started with `BEGIN IMMEDIATE`, so across all windows of the app only one change is saved at a time and each starts from the latest data. Each operation checks the state again inside the lock.
- A pending claim makes a giveaway *Claim Pending*. So of two, or eight, buyers claiming it at the same moment, only the first succeeds; the others are told it is no longer available.
- Accepting a request declines the other open requests on the listing, so a seller accepting two offers at once makes one deal.
- Tests: `RequestFlowTest` (two and eight buyers claiming at once; two offers accepted at once), `TwoWindowsTest` (two windows of the app on one database).

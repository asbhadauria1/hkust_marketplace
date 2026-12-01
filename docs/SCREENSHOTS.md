# HKUST Marketplace: screenshots

The app running with its demo data in a 1280 × 800 window (`./mvnw clean javafx:run`; the demo accounts are in the [README](../README.md#2-demo-accounts)). The screenshots follow one session in order:

1. a seller posts a listing;
2. the admin reviews it and checks the moderation screens;
3. a new buyer registers;
4. the demo buyer `alice` acts on listings and deals;
5. the seller answers.

Each caption names the task and gives the **input** and the **output**.

**Contents:** [Welcome](#1-welcome) · [Seller: posting a listing](#2-seller-portal-task-2-posting-a-listing) · [Admin](#3-admin-portal-task-3) · [Buyer registration and login](#4-buyer-registration-and-login-tasks-11-12) · [Buyer](#5-buyer-portal-task-1-as-alice) · [Seller: answering](#6-seller-portal-task-2-answering)

---

## 1. Welcome

![Welcome screen](screenshots/01-welcome.png)

**Output:** one entry per user type, each opening its own login screen (Tasks 1.2, 2.2, 3.1). **Reset demo data** restores the demo data.

---

## 2. Seller Portal (Task 2): posting a listing

### My Listings (Task 2.4)

![My Listings](screenshots/10-seller-my-listings.png)

**Input:** log in as `charlie`.
**Output:** the seller's listings with type, category, price, views and status: a rejected listing shows the admin's reason, and a sold listing's Edit and Delete are muted, because a listing with a deal cannot be changed.

### Create New Listing (Task 2.3)

![Create New Listing form, filled in](screenshots/11-seller-create-listing.png)

![Create New Listing form: the photo](screenshots/11b-seller-create-listing-photo.png)

**Input:**
- type For Sale (chosen first, as it changes the rest of the form);
- "Desk Lamp with USB Port", Furniture, Like New and a description;
- price HK$ 120 and meet-up at the Atrium;
- one photo. The first photo is the thumbnail; up to six are allowed.

![Listing submitted](screenshots/12-seller-listing-submitted.png)

![The new listing is Pending Review](screenshots/13-seller-listing-pending.png)

**Output:** after a confirmation, the listing is submitted, appears in My Listings as *Pending Review*, and the admin is notified.

---

## 3. Admin Portal (Task 3)

### Listing Review & Approval (Task 3.2)

![Listing Review & Approval](screenshots/20-admin-listing-review.png)

**Output:** the two submissions awaiting review, oldest first, each with:
- its seller (username and full name);
- category, condition, price and meet-up location;
- description, photos and submitted date.

![Approving a listing](screenshots/21-admin-approve.png)

**Input:** Approve on the lamp.
**Output:** after this confirmation, the lamp goes live and its seller is notified.

![Rejecting with a reason](screenshots/22-admin-reject-reason.png)

**Input:** Reject on the Mini Fridge, with a reason.
**Output:** Continue stays disabled until a reason is written. The reason is stored with the listing and sent to the seller.

### Manage All Listings (Task 3.7)

![Manage All Listings](screenshots/23-admin-all-listings.png)

**Output:** every listing whatever its status, with search and filters. ⚠ in the sidebar counts listings with open reports from buyers.

![A listing's reports](screenshots/24-admin-reports.png)

**Input:** Reports on the MacBook Charger.
**Output:** each report with its reporter and reason. The admin either dismisses the reports or removes the listing with a reason, which notifies the buyers with an open request on it.

### Manage All Users (Task 3.3)

![Manage All Users](screenshots/25-admin-users.png)

![A user's details](screenshots/26-admin-user-details.png)

**Input:** View on Diana Ng.
**Output:** her profile, listings, deals and the ratings she received, including one she flagged.

### All Deals Record (Task 3.5)

![All Deals Record](screenshots/27-admin-all-deals.png)

**Output:** every deal with:
- item, buyer and seller;
- deal type;
- start date and return / completion date;
- status.

It can be filtered by keyword, type, status, buyer, seller and a date range.

### Seller Ratings Overview (Task 3.8)

![Seller Ratings Overview](screenshots/28-admin-seller-ratings.png)

**Output:** each seller's average over the visible ratings, then every rating with filters. The flagged 1★ review can be hidden, or kept visible, which dismisses the flag.

### Notification board (Task 3.6)

![Admin notifications](screenshots/29-admin-notifications.png)

**Output:** timestamped, categorised notifications: new submissions, a reported listing, a flagged review. Clicking one opens its item.

---

## 4. Buyer registration and login (Tasks 1.1, 1.2)

![Registration problems](screenshots/30-buyer-register-errors.png)

**Input:** username `alice` (already taken) and password `abc`.
**Output:** every problem at once: the password is too weak (the rules are shown under the field) and the username is taken.

![A valid registration](screenshots/31-buyer-register-filled.png)

![Registration successful](screenshots/32-buyer-register-done.png)

**Input:** username `dana`, full name Dana Lau, a strong password typed twice, residence Hall V.
**Output:** the buyer account is created, and the login screen opens.

![Login error](screenshots/33-buyer-login-error.png)

**Input:** `alice` with a wrong password.
**Output:** "Username or password is incorrect.", which doesn't reveal which of the two was wrong.

---

## 5. Buyer Portal (Task 1), as `alice`

### Browse Marketplace (Task 1.3)

![Browse Marketplace](screenshots/40-buyer-browse.png)

**Output:** the live listings, newest first. Each card shows:
- thumbnail and title;
- type, and price or lending terms;
- category and condition;
- seller and meet-up location;
- posted date and availability.

![Filtered and sorted](screenshots/41-buyer-browse-filtered.png)

**Input:** type For Sale, sorted by price from low to high.
**Output:** the three listings that match, cheapest first. A keyword, category, condition and price range can be added too.

### Listing details (Task 1.4)

![Listing details](screenshots/42-buyer-listing-detail.png)

**Input:** click the new lamp.
**Output:**
- all photos and every listing field;
- the availability;
- the seller, with average rating and reviews;
- a meet-up point suggested from alice's residence (Hall III → Student Halls);
- the Make Offer, Chat and Report listing buttons.

Opening the page counts one view.

### Make an offer (Task 1.5)

![Make Offer](screenshots/43-buyer-make-offer.png)

**Input:** HK$ 100 and a message. The price box starts at the asking price.

![Offer sent](screenshots/44-buyer-offer-sent.png)

**Output:** the offer is sent and the seller is notified. It is followed in My Deals.

### Chat with the seller (Task 1.5)

![Chat](screenshots/45-buyer-chat.png)

**Input:** a question about the lamp.
**Output:** the message in the listing's thread, which the seller shares and both can search. From here the buyer can also send a formal Make Offer.

### Borrow request with an invalid period (Task 1.5)

![Borrow request refused](screenshots/46-buyer-borrow-error.png)

**Input:** Request To Borrow the calculator, starting yesterday.
**Output:** the form stays open with the reason, so the period can be corrected without retyping the rest.

### My Deals (Task 1.6)

![My Deals](screenshots/47-buyer-my-deals.png)

**Output:** the open offers, borrow requests and claims, then the deals in progress and the past deals, each with its seller, type and status. The seller's counter-offer on the charger waits for an answer.

![Accepting a counter-offer](screenshots/48-buyer-accept-counter.png)

**Input:** Accept counter-offer (HK$ 230).
**Output:** after this confirmation, the deal is in progress and the listing is *Reserved*.

![Rating the seller](screenshots/49-buyer-rate-seller.png)

**Input:** Mark as complete on the charger, then 4 stars and a review (Task 1.10).
**Output:** the rating is recorded and the seller notified. A missing star rating or review would be shown in this form.

### Deal History (Task 1.9)

![Deal History](screenshots/50-buyer-deal-history.png)

**Output:** the finished deals, newest first: item, seller, deal date, Bought / Borrowed / Received, outcome, price and the rating given. Filters cover the item, category, seller and a date range.

![A deal's details](screenshots/51-buyer-deal-details.png)

**Input:** View deal on the charger.
**Output:** the deal's details with the rating alice gave.

### Report a listing (Task 1.4)

![Reporting a listing](screenshots/52-buyer-report.png)

![Report submitted](screenshots/53-buyer-report-sent.png)

**Input:** Report listing on the calculus textbook, with a reason.
**Output:** the report is submitted and the admin is notified. A listing can be reported once per buyer.

### Notification board (Task 1.8)

![Buyer notifications](screenshots/54-buyer-notifications.png)

**Output:** alice's notifications, timestamped and categorised. Clicking one opens its item: here, the counter-offer in My Deals.

---

## 6. Seller Portal (Task 2): answering

### Offer / Request Management (Task 2.5)

![Offers and requests](screenshots/60-seller-offers-inbox.png)

**Output:** the open offers on charlie's listings, including alice's offer on the lamp. Each request has Accept, Decline, Counter and Chat.

![Counter-offer](screenshots/61-seller-counter-offer.png)

**Input:** Counter with HK$ 110 and a message.
**Output:** the buyer is notified and answers in My Deals.

### Seller Stats (Task 2.8)

![Seller Stats](screenshots/62-seller-stats.png)

**Output:**
- the numbers: listings, total views, requests received, completed deals and average rating;
- a bar chart of views and requests per listing;
- a pie chart of completed deals by type.

### Reviews and feedback (Task 2.9)

![Reviews and feedback](screenshots/63-seller-reviews.png)

![Replying to a review](screenshots/64-seller-reply.png)

**Input:** Reply to alice's new 4★ review.
**Output:** the reply is shown under the review and sent to alice as a notification. A review can also be flagged as inappropriate for the admin.

### Notification board (Task 2.7)

![Seller notifications](screenshots/65-seller-notifications.png)

**Output:** charlie's notifications from this session:
- the listing approved;
- the new offer and chat message;
- the counter-offer accepted;
- the deal completed;
- the new rating.

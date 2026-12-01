-- HKUST Marketplace: the database schema (SQLite).
--
-- One table per kind of record. Records point to each other by key, and the REFERENCES clauses make
-- the database refuse any change that would leave a reference pointing to a record that does not
-- exist. They are checked when a change is committed (DEFERRABLE INITIALLY DEFERRED), so one change
-- may add a record and the records pointing to it in any order. The app never deletes a record:
-- deleting a listing or an account changes its status, so deals, ratings and chats keep every record
-- they point to.
--
-- How values are stored:
--   dates and times   ISO-8601 text, e.g. 2026-11-26T14:30:05
--   amounts (HK$)     decimal text, e.g. 180.00 (exact, unlike a floating-point number)
--   durations         ISO-8601 text, e.g. PT336H (14 days)
--   yes / no          the integer 1 or 0
--   choices           the name of the Java enumeration value, e.g. PENDING_REVIEW
--
-- PRAGMA application_id marks the file as a marketplace database and PRAGMA user_version holds the
-- version of this schema (DataStore.SCHEMA_VERSION). The app sets aside a database of another
-- version rather than read it.

-- Buyers, sellers and the admin: one table, as usernames are unique across all three roles.
CREATE TABLE users (
    username        TEXT NOT NULL PRIMARY KEY,  -- lower case
    role            TEXT NOT NULL,              -- BUYER, SELLER or ADMIN
    full_name       TEXT NOT NULL,
    password_hash   TEXT,                       -- pbkdf2$<iterations>$<salt>$<hash>, never the password;
                                                -- erased when the account is deleted
    account_status  TEXT NOT NULL,              -- ACTIVE, DEACTIVATED or DELETED
    registered_at   TEXT NOT NULL,
    residence_hall  TEXT,                       -- buyers only
    bio             TEXT                        -- sellers only
);

-- A seller's preferred meet-up locations, in the seller's order.
CREATE TABLE seller_meetup_locations (
    seller_username TEXT    NOT NULL REFERENCES users (username) DEFERRABLE INITIALLY DEFERRED,
    position        INTEGER NOT NULL,           -- 0, 1, 2...
    location        TEXT    NOT NULL,           -- e.g. LIBRARY
    PRIMARY KEY (seller_username, position)
);

CREATE TABLE listings (
    id               TEXT    NOT NULL PRIMARY KEY,  -- L1001, L1002...
    seller_username  TEXT    NOT NULL REFERENCES users (username) DEFERRABLE INITIALLY DEFERRED,
    listing_type     TEXT    NOT NULL,          -- SELL, LEND or GIVEAWAY
    title            TEXT    NOT NULL,
    description      TEXT    NOT NULL,
    category         TEXT    NOT NULL,
    item_condition   TEXT    NOT NULL,
    price            TEXT,                      -- SELL listings only
    lending_duration TEXT,                      -- LEND listings only
    meetup_location  TEXT    NOT NULL,
    status           TEXT    NOT NULL,          -- PENDING_REVIEW, LIVE, REJECTED, RESERVED, LENT, SOLD,
                                                -- GIVEN, REMOVED (by the Admin) or DELETED (by the seller)
    submitted_at     TEXT    NOT NULL,
    posted_at        TEXT,                      -- when the Admin approved it
    rejection_reason TEXT,
    removal_reason   TEXT,
    view_count       INTEGER NOT NULL CHECK (view_count >= 0)
);

-- Up to six photos per listing, in order; the first is the thumbnail. The images themselves are
-- files in the photos folder beside the database.
CREATE TABLE listing_photos (
    listing_id    TEXT    NOT NULL REFERENCES listings (id) DEFERRABLE INITIALLY DEFERRED,
    position      INTEGER NOT NULL,             -- 0, 1, 2...
    image_file    TEXT    NOT NULL,             -- the stored copy of the image
    display_order INTEGER NOT NULL,
    PRIMARY KEY (listing_id, position)
);

-- What buyers ask for: offers (SELL listings), borrow requests (LEND) and claims (GIVEAWAY), with
-- the seller's answer or counter-offer.
CREATE TABLE requests (
    id              TEXT NOT NULL PRIMARY KEY,  -- R1001...
    kind            TEXT NOT NULL,              -- OFFER, BORROW or CLAIM
    listing_id      TEXT NOT NULL REFERENCES listings (id) DEFERRABLE INITIALLY DEFERRED,
    buyer_username  TEXT NOT NULL REFERENCES users (username) DEFERRABLE INITIALLY DEFERRED,
    created_at      TEXT NOT NULL,
    message         TEXT,
    status          TEXT NOT NULL,              -- PENDING, COUNTERED, ACCEPTED, DECLINED or CANCELLED
    counter_message TEXT,
    responded_at    TEXT,
    offer_price     TEXT,                       -- offers: the price offered
    counter_price   TEXT,                       -- offers: the seller's counter-offer
    proposed_start  TEXT,                       -- borrow requests: the period asked for
    proposed_end    TEXT,
    counter_start   TEXT,                       -- borrow requests: the seller's counter period
    counter_end     TEXT
);

-- One deal per accepted request.
CREATE TABLE deals (
    id              TEXT    NOT NULL PRIMARY KEY,   -- D1001...
    request_id      TEXT    NOT NULL UNIQUE REFERENCES requests (id) DEFERRABLE INITIALLY DEFERRED,
    listing_id      TEXT    NOT NULL REFERENCES listings (id) DEFERRABLE INITIALLY DEFERRED,
    buyer_username  TEXT    NOT NULL REFERENCES users (username) DEFERRABLE INITIALLY DEFERRED,
    seller_username TEXT    NOT NULL REFERENCES users (username) DEFERRABLE INITIALLY DEFERRED,
    deal_type       TEXT    NOT NULL,           -- PURCHASE, BORROW or GIVEAWAY
    agreed_price    TEXT,                       -- purchases only
    start_date      TEXT    NOT NULL,
    due_date        TEXT,                       -- borrowings only
    completed_date  TEXT,
    status          TEXT    NOT NULL,           -- IN_PROGRESS, COMPLETED, RETURNED, AUTO_RETURNED or CANCELLED
    reminder_sent   INTEGER NOT NULL CHECK (reminder_sent IN (0, 1))
);

-- A buyer's rating of the seller, one per finished deal, with the seller's reply and moderation.
CREATE TABLE reviews (
    id              TEXT    NOT NULL PRIMARY KEY,   -- V1001...
    deal_id         TEXT    NOT NULL UNIQUE REFERENCES deals (id) DEFERRABLE INITIALLY DEFERRED,
    listing_id      TEXT    NOT NULL REFERENCES listings (id) DEFERRABLE INITIALLY DEFERRED,
    buyer_username  TEXT    NOT NULL REFERENCES users (username) DEFERRABLE INITIALLY DEFERRED,
    seller_username TEXT    NOT NULL REFERENCES users (username) DEFERRABLE INITIALLY DEFERRED,
    stars           INTEGER NOT NULL CHECK (stars BETWEEN 1 AND 5),
    comment         TEXT    NOT NULL,
    created_at      TEXT    NOT NULL,
    seller_reply    TEXT,
    seller_reply_at TEXT,
    flagged         INTEGER NOT NULL CHECK (flagged IN (0, 1)),   -- flagged by the seller, awaiting the Admin
    flag_reason     TEXT,
    hidden          INTEGER NOT NULL CHECK (hidden IN (0, 1))     -- hidden by the Admin
);

-- One chat per buyer per listing, between the buyer and the listing's seller.
CREATE TABLE chat_threads (
    id              TEXT NOT NULL PRIMARY KEY,  -- T1001...
    listing_id      TEXT NOT NULL REFERENCES listings (id) DEFERRABLE INITIALLY DEFERRED,
    buyer_username  TEXT NOT NULL REFERENCES users (username) DEFERRABLE INITIALLY DEFERRED,
    seller_username TEXT NOT NULL REFERENCES users (username) DEFERRABLE INITIALLY DEFERRED,
    started_at      TEXT NOT NULL,
    UNIQUE (listing_id, buyer_username)
);

CREATE TABLE chat_messages (
    id              TEXT    NOT NULL PRIMARY KEY,   -- M1001...
    thread_id       TEXT    NOT NULL REFERENCES chat_threads (id) DEFERRABLE INITIALLY DEFERRED,
    sender_username TEXT    NOT NULL REFERENCES users (username) DEFERRABLE INITIALLY DEFERRED,
    content         TEXT    NOT NULL,
    sent_at         TEXT    NOT NULL,
    request_id      TEXT    REFERENCES requests (id) DEFERRABLE INITIALLY DEFERRED,  -- set when the message
                                                -- carried a formal offer or borrow request
    is_read         INTEGER NOT NULL CHECK (is_read IN (0, 1))
);

CREATE TABLE notifications (
    id                 TEXT    NOT NULL PRIMARY KEY,    -- N1001...
    recipient_username TEXT    NOT NULL REFERENCES users (username) DEFERRABLE INITIALLY DEFERRED,
    category           TEXT    NOT NULL,        -- DEAL, MESSAGE, REMINDER, LISTING, REVIEW, REPORT or ACCOUNT
    title              TEXT    NOT NULL,
    message            TEXT    NOT NULL,
    created_at         TEXT    NOT NULL,
    related_type       TEXT,                    -- what it is about: LISTING, REQUEST, DEAL, THREAD,
    related_id         TEXT,                    -- REVIEW, REPORT or USER, and that record's key
    is_read            INTEGER NOT NULL CHECK (is_read IN (0, 1))
);

-- Buyers' reports of inappropriate listings: one per buyer per listing.
CREATE TABLE listing_reports (
    id                TEXT NOT NULL PRIMARY KEY,    -- P1001...
    listing_id        TEXT NOT NULL REFERENCES listings (id) DEFERRABLE INITIALLY DEFERRED,
    reporter_username TEXT NOT NULL REFERENCES users (username) DEFERRABLE INITIALLY DEFERRED,
    reason            TEXT NOT NULL,
    reported_at       TEXT NOT NULL,
    status            TEXT NOT NULL,            -- OPEN, DISMISSED or RESOLVED
    UNIQUE (listing_id, reporter_username)
);

-- How many keys each table has handed out (L for listings, R for requests...), so a key is never
-- used twice.
CREATE TABLE id_counters (
    prefix     TEXT    NOT NULL PRIMARY KEY,
    last_value INTEGER NOT NULL
);

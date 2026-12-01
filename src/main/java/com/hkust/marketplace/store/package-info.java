/**
 * The data store: an SQLite database (the tables of {@code db/schema.sql}), the working copy of its
 * tables under one lock, each change saved in one transaction (all or nothing), and the demo data.
 */
package com.hkust.marketplace.store;

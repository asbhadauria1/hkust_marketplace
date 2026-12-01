package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.PasswordHasher;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.store.DataStore;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.*;
import java.util.List;

/** A fresh, empty marketplace with a controllable clock and a few accounts, for service tests. */
final class TestWorld {
    static final String PW = "Password1!";

    /** A clock the tests can move forward. */
    static final class MutableClock extends Clock {
        private Instant now = LocalDateTime.of(2026, 11, 10, 12, 0).atZone(ZoneId.systemDefault()).toInstant();
        @Override public ZoneId getZone() { return ZoneId.systemDefault(); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
        void advance(Duration d) { now = now.plus(d); }
    }

    final MutableClock clock = new MutableClock();
    final DataStore store = DataStore.inMemory(clock, false);
    final Services svc;
    final Session admin, seller, seller2, buyer, buyer2;

    TestWorld() {
        try {
            svc = new Services(store, Files.createTempDirectory("photos"));
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        }
        store.write(() -> store.users().put("admin@ust.hk",
                new Admin("admin@ust.hk", "Admin", PasswordHasher.hash(PW), LocalDateTime.now(clock))));
        admin = svc.auth().login("admin@ust.hk", PW, UserRole.ADMIN);
        seller = register(UserRole.SELLER, "sam", "Sam Seller");
        seller2 = register(UserRole.SELLER, "sue", "Sue Seller");
        buyer = register(UserRole.BUYER, "bea", "Bea Buyer");
        buyer2 = register(UserRole.BUYER, "ben", "Ben Buyer");
    }

    Session register(UserRole role, String username, String name) {
        svc.auth().register(new AuthService.Registration(role, username, name, PW, PW, null, null, List.of()));
        return svc.auth().login(username, PW, role);
    }

    static ListingDraft draft(ListingType type) {
        return new ListingDraft(type, "Desk lamp", "A nice lamp", Category.FURNITURE, ItemCondition.USED,
                type == ListingType.SELL ? new BigDecimal("100") : null,
                type == ListingType.LEND ? Duration.ofDays(7) : null, MeetupLocation.LIBRARY, List.of());
    }

    /** Creates a listing for {@code owner} and has the admin approve it. */
    Listing liveListing(Session owner, ListingDraft d) {
        Listing l = svc.listings().create(owner, d);
        svc.listings().approve(admin, l.getId());
        return l;
    }

    Listing liveListing(ListingType type) { return liveListing(seller, draft(type)); }

    LocalDateTime now() { return LocalDateTime.now(clock); }

    /** Asserts that {@code call} is refused with a ValidationException that lists {@code problem}. */
    static void assertProblem(String problem, org.junit.jupiter.api.function.Executable call) {
        ValidationException e = org.junit.jupiter.api.Assertions.assertThrows(ValidationException.class, call);
        org.junit.jupiter.api.Assertions.assertTrue(e.getErrors().contains(problem), e.getErrors().toString());
    }

    long notificationsFor(Session s, String titleContains) {
        return svc.notifications().list(s).stream().filter(n -> n.getTitle().contains(titleContains)).count();
    }
}

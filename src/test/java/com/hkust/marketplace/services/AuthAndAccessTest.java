package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.security.Session;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AuthAndAccessTest {
    final TestWorld w = new TestWorld();

    @Test
    void usernameIsUniqueAcrossRolesIgnoringCase() {
        ValidationException e = assertThrows(ValidationException.class, () -> w.svc.auth().register(
                new AuthService.Registration(UserRole.BUYER, "SAM", "Other", TestWorld.PW, TestWorld.PW, null, null, List.of())));
        assertTrue(e.getMessage().contains("already taken"));
    }

    @Test
    void registrationReportsAllProblems() {
        ValidationException e = assertThrows(ValidationException.class, () -> w.svc.auth().register(
                new AuthService.Registration(UserRole.SELLER, "x", " ", "weak", "weak", null, null, List.of())));
        assertEquals(3, e.getErrors().size(), e.getMessage()); // username length, full name, weak password
        assertTrue(e.getMessage().contains("a symbol"));
    }

    @Test
    void mismatchedConfirmationIsRejected() {
        assertThrows(ValidationException.class, () -> w.svc.auth().register(new AuthService.Registration(
                UserRole.BUYER, "newbie", "New", TestWorld.PW, "Password1?", null, null, List.of())));
    }

    @Test
    void passwordIsStoredHashed() {
        String hash = w.svc.users().me(w.seller).getPasswordHash();
        assertNotEquals(TestWorld.PW, hash);
        assertTrue(hash.startsWith("pbkdf2$"));
    }

    @Test
    void loginDoesNotRevealWhichCredentialIsWrong() {
        String unknown = assertThrows(ServiceException.class, () -> w.svc.auth().login("nobody", TestWorld.PW, UserRole.SELLER)).getMessage();
        String wrongPw = assertThrows(ServiceException.class, () -> w.svc.auth().login("sam", "Wrong1!!x", UserRole.SELLER)).getMessage();
        assertEquals(unknown, wrongPw);
    }

    @Test
    void accountMustMatchThePortal() {
        ServiceException e = assertThrows(ServiceException.class, () -> w.svc.auth().login("bea", TestWorld.PW, UserRole.SELLER));
        assertTrue(e.getMessage().contains("buyer account"));
        assertThrows(ServiceException.class, () -> w.svc.auth().login("sam", TestWorld.PW, UserRole.ADMIN));
    }

    @Test
    void deactivatedAccountCannotLogInAndLosesAccessMidSession() {
        w.svc.users().setActive(w.admin, "sam", false);
        assertThrows(ServiceException.class, () -> w.svc.auth().login("sam", TestWorld.PW, UserRole.SELLER));
        assertThrows(AccessDeniedException.class, () -> w.svc.listings().myListings(w.seller));
    }

    @Test
    void buyerSessionCannotCallSellerOrAdminOperations() {
        assertThrows(AccessDeniedException.class, () -> w.svc.listings().create(w.buyer, TestWorld.draft(ListingType.SELL)));
        assertThrows(AccessDeniedException.class, () -> w.svc.stats().forSeller(w.buyer));
        assertThrows(AccessDeniedException.class, () -> w.svc.listings().pendingReview(w.buyer));
        assertThrows(AccessDeniedException.class, () -> w.svc.listings().pendingReview(w.seller));
        assertThrows(AccessDeniedException.class, () -> w.svc.listings().myListings(null));
    }

    @Test
    void sessionsCannotBeForged() {
        // Only AuthService.login makes sessions: no code can build one for an account or role.
        assertEquals(0, Session.class.getConstructors().length, "Session has no public constructor");
        // Another marketplace with the same accounts issues sessions for the very same usernames
        // and roles, the admin's included. This one refuses them all: a session counts only where
        // its password was checked.
        TestWorld other = new TestWorld();
        assertThrows(AccessDeniedException.class, () -> w.svc.users().listUsers(other.admin));
        assertThrows(AccessDeniedException.class, () -> w.svc.users().deleteUser(other.admin, "bea"));
        assertThrows(AccessDeniedException.class, () -> w.svc.listings().myListings(other.seller));
        assertThrows(AccessDeniedException.class, () -> w.svc.deals().forBuyer(other.buyer));
        assertEquals(4, w.svc.users().listUsers(w.admin).size(), "its own admin session works");
        assertEquals("Session[bea, BUYER]", w.buyer.toString(), "the secret token is never shown");
    }

    @Test
    void aSessionIsRefusedOnceItEnds() {
        Listing giveaway = w.liveListing(ListingType.GIVEAWAY);
        assertEquals("bea", w.svc.users().me(w.buyer).getUsername());
        w.buyer.end(); // logout
        AccessDeniedException e = assertThrows(AccessDeniedException.class, () -> w.svc.users().me(w.buyer));
        assertEquals("Your session is no longer valid. Please log in again.", e.getMessage());
        assertThrows(AccessDeniedException.class, () -> w.svc.requests().submitClaim(w.buyer, giveaway.getId()));
        w.buyer.end(); // ending it again does nothing
        Session again = w.svc.auth().login("bea", TestWorld.PW, UserRole.BUYER);
        assertEquals("bea", w.svc.users().me(again).getUsername(), "logging in again gives a new session");
        assertThrows(AccessDeniedException.class, () -> w.svc.users().me(w.buyer), "the old one stays ended");
    }

    @Test
    void sellerCannotTouchAnotherSellersListing() {
        Listing l = w.liveListing(ListingType.SELL);
        assertThrows(AccessDeniedException.class, () -> w.svc.listings().delete(w.seller2, l.getId()));
        assertThrows(AccessDeniedException.class,
                () -> w.svc.listings().update(w.seller2, l.getId(), TestWorld.draft(ListingType.SELL)));
    }

    @Test
    void changePasswordChecksCurrentStrengthAndDifference() {
        assertThrows(ValidationException.class, () -> w.svc.users().changePassword(w.seller, "bad", "NewPass1!", "NewPass1!"));
        assertThrows(ValidationException.class, () -> w.svc.users().changePassword(w.seller, TestWorld.PW, "weak", "weak"));
        assertThrows(ValidationException.class, () -> w.svc.users().changePassword(w.seller, TestWorld.PW, TestWorld.PW, TestWorld.PW));
        w.svc.users().changePassword(w.seller, TestWorld.PW, "NewPass1!", "NewPass1!");
        assertNotNull(w.svc.auth().login("sam", "NewPass1!", UserRole.SELLER));
    }

    @Test
    void sellerProfileUpdateValidatesAndNotifiesAdmin() {
        assertThrows(ValidationException.class, () -> w.svc.users().updateSellerProfile(w.seller, "  ", null, List.of()));
        w.svc.users().updateSellerProfile(w.seller, "Samuel", "Hi", List.of(MeetupLocation.ATRIUM, MeetupLocation.LIBRARY));
        Seller me = (Seller) w.svc.users().me(w.seller);
        assertEquals("Samuel", me.getFullName());
        assertEquals(2, me.getPreferredMeetupLocations().size());
        assertTrue(w.notificationsFor(w.admin, "Account updated") > 0);
    }

    @Test
    void takenUsernameIsReportedWithTheOtherProblems() {
        ValidationException e = assertThrows(ValidationException.class, () -> w.svc.auth().register(
                new AuthService.Registration(UserRole.BUYER, "sam", "Sam Again", "weak", "weak", null, null, List.of())));
        assertTrue(e.getErrors().stream().anyMatch(m -> m.contains("already taken")), e.getMessage());
        assertTrue(e.getErrors().stream().anyMatch(m -> m.contains("too weak")), e.getMessage());
    }

    @Test
    void wrongPortalMessageUsesTheRightArticle() {
        String admin = assertThrows(ServiceException.class, () -> w.svc.auth().login("admin@ust.hk", TestWorld.PW, UserRole.SELLER)).getMessage();
        assertTrue(admin.startsWith("This is an admin account."), admin);
        String buyer = assertThrows(ServiceException.class, () -> w.svc.auth().login("bea", TestWorld.PW, UserRole.SELLER)).getMessage();
        assertTrue(buyer.startsWith("This is a buyer account."), buyer);
    }
}

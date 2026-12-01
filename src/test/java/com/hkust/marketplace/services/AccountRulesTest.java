package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static com.hkust.marketplace.services.TestWorld.assertProblem;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Registration and login (Tasks 1.1, 1.2, 2.1, 2.2, 3.1), profile and password changes
 * (Tasks 1.7, 2.6, 3.4) and what deleting an account does to its open requests (Task 3.3).
 */
class AccountRulesTest {
    final TestWorld w = new TestWorld();

    private static AuthService.Registration buyer(String username, String password, String residence) {
        return new AuthService.Registration(UserRole.BUYER, username, "New Buyer", password, password, residence, null, List.of());
    }

    @Test
    void registrationChecksEveryField() {
        assertThrows(ServiceException.class, () -> w.svc.auth().register(new AuthService.Registration(UserRole.ADMIN,
                "boss", "Boss", TestWorld.PW, TestWorld.PW, null, null, List.of())), "admins cannot sign up");
        assertProblem("Username must be 3–30 characters.", () -> w.svc.auth().register(buyer("ab", TestWorld.PW, null)));
        assertProblem("Username may only contain letters, digits and . _ @ -",
                () -> w.svc.auth().register(buyer("bad name", TestWorld.PW, null)));
        assertProblem("Password is required.", () -> w.svc.auth().register(buyer("newbie", "", null)));
        assertProblem("Please choose a residence from the list.", () -> w.svc.auth().register(buyer("newbie", TestWorld.PW, "Mars")));
        assertProblem("Bio must be at most 300 characters.", () -> w.svc.auth().register(new AuthService.Registration(
                UserRole.SELLER, "newseller", "New Seller", TestWorld.PW, TestWorld.PW, null, "x".repeat(301), List.of())));
        User u = w.svc.auth().register(buyer("newbie", TestWorld.PW, "Hall III"));
        assertEquals("Hall III", ((Buyer) u).getResidenceHall());
    }

    @Test
    void loginNeedsBothFieldsAndAnAccountThatStillExists() {
        assertEquals("Please enter both your username and password.", assertThrows(ServiceException.class,
                () -> w.svc.auth().login(" ", TestWorld.PW, UserRole.BUYER)).getMessage());
        assertThrows(ServiceException.class, () -> w.svc.auth().login("bea", null, UserRole.BUYER));
        assertThrows(ServiceException.class, () -> w.svc.auth().login("nobody", TestWorld.PW, UserRole.BUYER));
        w.svc.users().deleteUser(w.admin, "ben");
        assertEquals("Username or password is incorrect.", assertThrows(ServiceException.class,
                () -> w.svc.auth().login("ben", TestWorld.PW, UserRole.BUYER)).getMessage(), "a deleted account");
        Session bea = w.svc.auth().login("  bea ", TestWorld.PW, UserRole.BUYER);
        assertEquals("bea", bea.username(), "spaces around the username are ignored");
        assertEquals(UserRole.BUYER, bea.role());
    }

    @Test
    void aNewPasswordMustBeGivenAndConfirmed() {
        assertProblem("New password is required.", () -> w.svc.users().changePassword(w.buyer, TestWorld.PW, "", ""));
        assertProblem("Passwords do not match.",
                () -> w.svc.users().changePassword(w.buyer, TestWorld.PW, "Better#Pass1", "Better#Pass2"));
        assertProblem("Current password is incorrect.",
                () -> w.svc.users().changePassword(w.buyer, null, "Better#Pass1", "Better#Pass1"));
        w.svc.users().changePassword(w.buyer, TestWorld.PW, "Better#Pass1", "Better#Pass1");
        assertNotNull(w.svc.auth().login("bea", "Better#Pass1", UserRole.BUYER));
        assertThrows(ServiceException.class, () -> w.svc.auth().login("bea", TestWorld.PW, UserRole.BUYER),
                "the old password no longer works");
    }

    @Test
    void profileDetailsAreValidated() {
        assertProblem("Please choose a residence from the list.", () -> w.svc.users().updateBuyerProfile(w.buyer, "Bea", "Mars"));
        assertProblem("Full name is required.", () -> w.svc.users().updateBuyerProfile(w.buyer, " ", null));
        w.svc.users().updateBuyerProfile(w.buyer, "Bea B.", null);
        assertEquals("Bea B.", w.svc.users().me(w.buyer).getFullName());
        assertProblem("Full name is required.", () -> w.svc.users().updateAdminProfile(w.admin, ""));
        w.svc.users().updateAdminProfile(w.admin, "Chief Admin");
        assertEquals("Chief Admin", w.svc.users().displayName("admin@ust.hk"));
        assertEquals(User.DELETED_NAME, w.svc.users().displayName("nobody"));
        assertTrue(w.svc.users().find(w.admin, "nobody").isEmpty());
    }

    @Test
    void deletingAnAccountCancelsItsOpenRequests() {
        Listing sale = w.liveListing(ListingType.SELL);
        w.svc.requests().submitOffer(w.buyer, sale.getId(), new BigDecimal("80"), null);
        w.svc.users().deleteUser(w.admin, "bea");
        assertTrue(w.svc.requests().forSeller(w.seller, true).isEmpty(), "the deleted buyer's offer is cancelled");
        assertEquals(1, w.notificationsFor(w.seller, "Request cancelled"));

        Listing other = w.liveListing(w.seller2, TestWorld.draft(ListingType.SELL));
        w.svc.requests().submitOffer(w.buyer2, other.getId(), new BigDecimal("80"), null);
        w.svc.users().deleteUser(w.admin, "sue");
        assertEquals(ListingStatus.REMOVED, other.getStatus(), "a deleted seller's listings are taken down");
        assertEquals(1, w.notificationsFor(w.buyer2, "Offer cancelled"));
        assertEquals("User not found.", assertThrows(ServiceException.class,
                () -> w.svc.users().deleteUser(w.admin, "sue")).getMessage(), "already deleted");
        assertThrows(ServiceException.class, () -> w.svc.users().deleteUser(w.admin, "admin@ust.hk"), "never the admin");
    }
}

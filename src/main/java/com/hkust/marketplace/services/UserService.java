package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.PasswordHasher;
import com.hkust.marketplace.security.PasswordPolicy;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.utils.AppConfig;

import java.time.LocalDateTime;
import java.util.*;

/**
 * Profiles (Tasks 1.7, 2.6, 3.4) and the Admin's user management (Task 3.3).
 * Deleting a user is a soft delete: the account is marked DELETED, its personal details and
 * password are erased and the username stays reserved; deals, reviews and chats are kept and
 * shown as from "Deleted user".
 */
public final class UserService {
    private final Services s;

    UserService(Services s) { this.s = s; }

    // ---------------------------------------------------------------- read

    /** Any account, deleted ones included, with everything stored about it: for the Admin only. */
    public Optional<User> find(Session admin, String username) {
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            return s.store.user(username);
        });
    }

    /**
     * What any logged-in user may see of a buyer or seller (a seller's public profile, whether an
     * account is active). It holds no password hash, and admin accounts are never shown.
     */
    public record PublicProfile(String username, String displayName, UserRole role, boolean active,
                                LocalDateTime registeredAt, String bio, List<MeetupLocation> meetupLocations) { }

    public Optional<PublicProfile> profile(Session session, String username) {
        return s.store.read(() -> {
            s.guard.require(session);
            return s.store.user(username).filter(u -> u.getRole() != UserRole.ADMIN).map(u -> new PublicProfile(
                    u.getUsername(), u.getDisplayName(), u.getRole(), u.isActive(), u.getRegisteredAt(),
                    u instanceof Seller seller ? seller.getBio() : null,
                    u instanceof Seller seller ? seller.getPreferredMeetupLocations() : List.of()));
        });
    }

    /** The caller's own account. */
    public User me(Session session) {
        return s.store.read(() -> s.guard.require(session));
    }

    /** Name to show for a username ("Deleted user" for deleted accounts). */
    public String displayName(String username) {
        return s.store.read(() -> s.store.user(username).map(User::getDisplayName).orElse(User.DELETED_NAME));
    }

    // ---------------------------------------------------------------- own profile

    public void updateBuyerProfile(Session session, String fullName, String residenceHall) {
        List<String> errors = new ArrayList<>();
        String name = Validate.required(errors, fullName, "Full name", AppConfig.FULL_NAME_MAX);
        if (residenceHall != null && !ResidenceHalls.ALL.contains(residenceHall)) errors.add("Please choose a residence from the list.");
        s.store.write(() -> {
            Buyer b = s.guard.requireBuyer(session);
            Validate.throwIfAny(errors);
            b.setFullName(name);
            b.setResidenceHall(residenceHall);
            notifyAdminOfUpdate(b);
        });
    }

    public void updateSellerProfile(Session session, String fullName, String bio, List<MeetupLocation> meetups) {
        List<String> errors = new ArrayList<>();
        String name = Validate.required(errors, fullName, "Full name", AppConfig.FULL_NAME_MAX);
        String cleanBio = Validate.optional(errors, bio, "Bio", AppConfig.BIO_MAX);
        s.store.write(() -> {
            Seller seller = s.guard.requireSeller(session);
            Validate.throwIfAny(errors);
            seller.setFullName(name);
            seller.setBio(cleanBio);
            seller.setPreferredMeetupLocations(meetups);
            notifyAdminOfUpdate(seller);
        });
    }

    public void updateAdminProfile(Session session, String fullName) {
        List<String> errors = new ArrayList<>();
        String name = Validate.required(errors, fullName, "Full name", AppConfig.FULL_NAME_MAX);
        s.store.write(() -> {
            Admin a = s.guard.requireAdmin(session);
            Validate.throwIfAny(errors);
            a.setFullName(name);
        });
    }

    /** Any role. Verifies the current password; the new one must be strong, different and confirmed. */
    public void changePassword(Session session, String current, String newPassword, String confirm) {
        String stored = s.store.read(() -> s.guard.require(session).getPasswordHash());
        if (!PasswordHasher.verify(current == null ? "" : current, stored)) {
            throw new ValidationException("Current password is incorrect.");
        }
        List<String> errors = new ArrayList<>();
        if (newPassword == null || newPassword.isEmpty()) {
            errors.add("New password is required.");
        } else {
            List<String> unmet = PasswordPolicy.unmetRules(newPassword);
            if (!unmet.isEmpty()) errors.add("New password is too weak. It needs " + String.join(", ", unmet) + ".");
            else if (newPassword.equals(current)) errors.add("New password must be different from the current one.");
            else if (!newPassword.equals(confirm)) errors.add("Passwords do not match.");
        }
        Validate.throwIfAny(errors);
        String hash = PasswordHasher.hash(newPassword);
        s.store.write(() -> s.guard.require(session).setPasswordHash(hash));
    }

    private void notifyAdminOfUpdate(User u) {
        s.notifications().sendToAdmins(NotificationCategory.ACCOUNT, "Account updated",
                u.getFullName() + " (@" + u.getUsername() + ") updated their profile.", RelatedType.USER, u.getUsername());
    }

    // ---------------------------------------------------------------- admin (Task 3.3)

    /** All buyers and sellers except deleted ones, newest first. */
    public List<User> listUsers(Session admin) {
        return searchUsers(admin, UserQuery.all());
    }

    /** Manage All Users filters (Task 3.3); null or blank fields mean "any". */
    public record UserQuery(String keyword, UserRole role, AccountStatus status) {
        public static UserQuery all() { return new UserQuery(null, null, null); }
    }

    /**
     * Buyers and sellers (never admins or deleted accounts) matching the filters, newest first.
     * The keyword is matched against the username and the full name.
     */
    public List<User> searchUsers(Session admin, UserQuery q) {
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            String kw = Search.keyword(q.keyword());
            return s.store.users().values().stream()
                    .filter(u -> u.getRole() != UserRole.ADMIN && !u.isDeleted())
                    .filter(u -> q.role() == null || u.getRole() == q.role())
                    .filter(u -> q.status() == null || u.getAccountStatus() == q.status())
                    .filter(u -> Search.contains(u.getUsername(), kw) || Search.contains(u.getFullName(), kw))
                    .sorted(Comparator.comparing(User::getRegisteredAt).reversed())
                    .toList();
        });
    }

    /** Active sellers by name: the Admin can add a listing only on behalf of one of them (UC-A07 S1). */
    public List<Seller> activeSellers(Session admin) {
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            return s.store.users().values().stream()
                    .filter(u -> u instanceof Seller && u.isActive())
                    .map(u -> (Seller) u)
                    .sorted(Comparator.comparing(User::getFullName, String.CASE_INSENSITIVE_ORDER))
                    .toList();
        });
    }

    /**
     * What the Admin's VIEW activity shows about a user (UC-A03 step 3.1) and what the DELETE
     * warning needs: their listings (sellers), deals as buyer or seller, ratings received
     * (hidden ones included) and given, the average of the visible ratings, the open requests
     * that deletion would cancel, the listings it would remove, and whether a deal is in progress.
     */
    public record UserOverview(User user, List<Listing> listings, List<Deal> deals, List<Review> ratingsReceived,
                               List<Review> ratingsGiven, OptionalDouble averageRating, long openRequests,
                               long listingsToRemove, boolean dealInProgress) { }

    public UserOverview overview(Session admin, String username) {
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            User u = existing(username);
            String name = u.getUsername();
            List<Listing> listings = s.store.listings().values().stream()
                    .filter(l -> l.getSellerUsername().equals(name))
                    .sorted(Comparator.comparing(Listing::getSubmittedAt).reversed()).toList();
            List<Deal> deals = s.store.deals().values().stream()
                    .filter(d -> d.getBuyerUsername().equals(name) || d.getSellerUsername().equals(name))
                    .sorted(Comparator.comparing(Deal::getStartDate).reversed()).toList();
            Comparator<Review> newest = Comparator.comparing(Review::getCreatedAt).reversed();
            List<Review> received = s.store.reviews().values().stream()
                    .filter(r -> r.getSellerUsername().equals(name)).sorted(newest).toList();
            List<Review> given = s.store.reviews().values().stream()
                    .filter(r -> r.getBuyerUsername().equals(name)).sorted(newest).toList();
            long openRequests = s.store.requests().values().stream()
                    .filter(r -> r.isOpen() && (r.getBuyerUsername().equals(name)
                            || s.store.listings().get(r.getListingId()).getSellerUsername().equals(name)))
                    .count();
            long toRemove = listings.stream().filter(l -> !l.getStatus().isLocked()).count();
            boolean inProgress = deals.stream().anyMatch(d -> d.getStatus() == DealStatus.IN_PROGRESS);
            return new UserOverview(u, listings, deals, received, given, s.reviews().averageRating(name),
                    openRequests, toRemove, inProgress);
        });
    }

    /** Admin adds a buyer or seller account (project brief: "manage all users ... add"). */
    public User adminCreateUser(Session admin, AuthService.Registration form) {
        s.store.read(() -> s.guard.requireAdmin(admin));
        return s.auth().register(form);
    }

    /**
     * Admin edits a user's details; the username cannot change. The full name is required; a null
     * residence (buyer) and a blank or null bio (seller) clear them; null meetups leave a seller's
     * meet-up locations unchanged.
     */
    public void adminEditUser(Session admin, String username, String fullName, String residenceHall,
                              String bio, List<MeetupLocation> meetups) {
        List<String> errors = new ArrayList<>();
        String name = Validate.required(errors, fullName, "Full name", AppConfig.FULL_NAME_MAX);
        String cleanBio = Validate.optional(errors, bio, "Bio", AppConfig.BIO_MAX);
        if (residenceHall != null && !ResidenceHalls.ALL.contains(residenceHall)) errors.add("Please choose a residence from the list.");
        s.store.write(() -> {
            s.guard.requireAdmin(admin);
            User u = existing(username);
            Validate.throwIfAny(errors);
            u.setFullName(name);
            if (u instanceof Buyer b) b.setResidenceHall(residenceHall);
            if (u instanceof Seller seller) {
                seller.setBio(cleanBio);
                if (meetups != null) seller.setPreferredMeetupLocations(meetups);
            }
            s.notifications().send(u.getUsername(), NotificationCategory.ACCOUNT, "Account details changed",
                    "The administrator updated your account details.", RelatedType.USER, u.getUsername());
        });
    }

    /**
     * Deactivates or reactivates an account. A deactivated user cannot log in and a deactivated
     * seller's listings are hidden from the marketplace; deals in progress continue. A deactivated
     * buyer's open requests are cancelled (and the sellers told), since the buyer can no longer
     * follow them up; a pending claim would otherwise keep a giveaway from everyone else. A
     * deactivated seller's open requests are cancelled the same way (and the buyers told): the
     * seller can no longer accept or decline them, and a pending claim would lock the giveaway.
     */
    public void setActive(Session admin, String username, boolean active) {
        s.store.write(() -> {
            s.guard.requireAdmin(admin);
            User u = existing(username);
            u.setAccountStatus(active ? AccountStatus.ACTIVE : AccountStatus.DEACTIVATED);
            if (!active && u instanceof Buyer) cancelRequestsBy(u.getUsername(), "the buyer's account was deactivated");
            if (!active && u instanceof Seller) {
                s.store.listings().values().stream()
                        .filter(l -> l.getSellerUsername().equals(u.getUsername()))
                        .forEach(l -> s.requests().cancelOpenRequests(l, "the seller's account was deactivated"));
            }
        });
    }

    /** Cancels the buyer's open requests and tells each seller why (inside a write). */
    private void cancelRequestsBy(String buyer, String why) {
        s.store.requests().values().stream()
                .filter(r -> r.isOpen() && r.getBuyerUsername().equals(buyer))
                .toList()
                .forEach(r -> {
                    r.setStatus(RequestStatus.CANCELLED);
                    r.setRespondedAt(s.now());
                    Listing l = s.store.listings().get(r.getListingId());
                    String kind = AuthService.withArticle(r.getKind().toLowerCase());
                    s.notifications().send(l.getSellerUsername(), NotificationCategory.DEAL, "Request cancelled",
                            Character.toUpperCase(kind.charAt(0)) + kind.substring(1) + " on \"" + l.getTitle()
                                    + "\" was cancelled because " + why + ".", RelatedType.REQUEST, r.getId());
                });
    }

    /** Soft delete (see class comment). Refused while the user has a deal in progress. */
    public void deleteUser(Session admin, String username) {
        s.store.write(() -> {
            s.guard.requireAdmin(admin);
            User u = existing(username);
            String name = u.getUsername();
            boolean dealInProgress = s.store.deals().values().stream().anyMatch(d -> d.getStatus() == DealStatus.IN_PROGRESS
                    && (d.getBuyerUsername().equals(name) || d.getSellerUsername().equals(name)));
            if (dealInProgress) {
                throw new ServiceException("This user has a deal in progress and cannot be deleted until it is "
                        + "completed or returned. Deactivate the account instead.");
            }
            if (u instanceof Seller) {
                s.store.listings().values().stream()
                        .filter(l -> l.getSellerUsername().equals(name) && !l.getStatus().isLocked())
                        .forEach(l -> {
                            s.requests().cancelOpenRequests(l, "the seller's account was deleted");
                            l.setStatus(ListingStatus.REMOVED);
                            l.setRemovalReason("Seller account deleted");
                            s.reports().resolveAll(l.getId()); // the listing is gone: nothing left to moderate
                        });
            }
            cancelRequestsBy(name, "the buyer's account was deleted");
            u.setAccountStatus(AccountStatus.DELETED);
            u.setFullName(User.DELETED_NAME);
            u.setPasswordHash(null);
            if (u instanceof Buyer b) b.setResidenceHall(null);
            if (u instanceof Seller seller) {
                seller.setBio(null);
                seller.setPreferredMeetupLocations(List.of());
            }
        });
    }

    private User existing(String username) {
        User u = s.store.user(username).orElse(null);
        if (u == null || u.isDeleted() || u.getRole() == UserRole.ADMIN) throw new ServiceException("User not found.");
        return u;
    }
}

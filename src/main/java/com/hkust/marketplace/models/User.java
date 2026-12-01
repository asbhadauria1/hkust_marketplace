package com.hkust.marketplace.models;

import java.time.LocalDateTime;

/**
 * Abstract account (class diagram: User {complete, disjoint} -> Buyer, Seller, Admin).
 * The username is the identity and is unique across all roles; it is stored in lower case.
 * Only a salted PBKDF2 hash of the password is kept (see security.PasswordHasher).
 *
 * Entities are mutated only by the service layer; controllers must treat them as read-only.
 */
public abstract class User {
    /** Shown instead of the name of a soft-deleted account. */
    public static final String DELETED_NAME = "Deleted user";

    private final String username;
    private String fullName;
    private String passwordHash;
    private AccountStatus accountStatus = AccountStatus.ACTIVE;
    private final LocalDateTime registeredAt;

    protected User(String username, String fullName, String passwordHash, LocalDateTime registeredAt) {
        this.username = username;
        this.fullName = fullName;
        this.passwordHash = passwordHash;
        this.registeredAt = registeredAt;
    }

    public abstract UserRole getRole();

    public String getUsername() { return username; }
    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public AccountStatus getAccountStatus() { return accountStatus; }
    public void setAccountStatus(AccountStatus accountStatus) { this.accountStatus = accountStatus; }
    public LocalDateTime getRegisteredAt() { return registeredAt; }

    public boolean isActive() { return accountStatus == AccountStatus.ACTIVE; }
    public boolean isDeleted() { return accountStatus == AccountStatus.DELETED; }

    /** Name to show to other users: "Deleted user" once the account is deleted. */
    public String getDisplayName() { return isDeleted() ? DELETED_NAME : fullName; }

    @Override public String toString() { return getDisplayName() + " (@" + username + ")"; }
}

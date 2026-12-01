package com.hkust.marketplace.models;

import java.time.LocalDateTime;

/** Admin account. There is no registration screen; the account is seeded (see store.SeedData). */
public class Admin extends User {
    public Admin(String username, String fullName, String passwordHash, LocalDateTime registeredAt) {
        super(username, fullName, passwordHash, registeredAt);
    }

    @Override public UserRole getRole() { return UserRole.ADMIN; }
}

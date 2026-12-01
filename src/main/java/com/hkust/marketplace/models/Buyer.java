package com.hkust.marketplace.models;

import java.time.LocalDateTime;

public class Buyer extends User {
    /** Optional residence hall or "Off-campus" (see ResidenceHalls), used for meet-up suggestions. */
    private String residenceHall;

    public Buyer(String username, String fullName, String passwordHash, LocalDateTime registeredAt) {
        super(username, fullName, passwordHash, registeredAt);
    }

    @Override public UserRole getRole() { return UserRole.BUYER; }
    public String getResidenceHall() { return residenceHall; }
    public void setResidenceHall(String residenceHall) { this.residenceHall = residenceHall; }
}

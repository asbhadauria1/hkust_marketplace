package com.hkust.marketplace.models;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Seller account. The derived attribute /averageRating of the class diagram is not stored:
 * ReviewService.averageRating computes it from the seller's non-hidden reviews.
 */
public class Seller extends User {
    private String bio;
    private ArrayList<MeetupLocation> preferredMeetupLocations = new ArrayList<>();

    public Seller(String username, String fullName, String passwordHash, LocalDateTime registeredAt) {
        super(username, fullName, passwordHash, registeredAt);
    }

    @Override public UserRole getRole() { return UserRole.SELLER; }
    public String getBio() { return bio; }
    public void setBio(String bio) { this.bio = bio; }
    public List<MeetupLocation> getPreferredMeetupLocations() { return List.copyOf(preferredMeetupLocations); }
    public void setPreferredMeetupLocations(List<MeetupLocation> locations) {
        this.preferredMeetupLocations = new ArrayList<>(locations == null ? List.of() : locations);
    }
}

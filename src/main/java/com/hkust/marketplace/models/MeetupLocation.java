package com.hkust.marketplace.models;

import java.util.Optional;

/** Predefined HKUST meet-up locations shared by all three portals (Figure 2). */
public enum MeetupLocation implements Labelled {
    ATRIUM("Atrium"), LIBRARY("Library"), LG7_CANTEEN("LG7 Canteen"),
    ACADEMIC_CONCOURSE("Academic Concourse"), NORTH_BUS_STATION("North Bus Station"),
    SOUTH_BUS_STATION("South Bus Station"), STUDENT_HALLS("Student Halls");

    private final String label;
    MeetupLocation(String label) { this.label = label; }
    @Override public String label() { return label; }

    /**
     * The meet-up point nearest to where a buyer lives, suggested on a listing's detail page
     * (UC-B04): the student halls for a hall resident, the North Bus Station (the campus entrance)
     * for someone living off campus; empty when no residence was given.
     */
    public static Optional<MeetupLocation> nearestTo(String residence) {
        if (residence == null || residence.isBlank()) return Optional.empty();
        return Optional.of(ResidenceHalls.OFF_CAMPUS.equals(residence) ? NORTH_BUS_STATION : STUDENT_HALLS);
    }
}

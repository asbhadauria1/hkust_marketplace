package com.hkust.marketplace.models;

import java.util.List;

/** Residence options for buyers (Task 1.1), used for meet-up suggestions. */
public final class ResidenceHalls {
    public static final String OFF_CAMPUS = "Off-campus";
    public static final List<String> ALL = List.of(
            "Hall I", "Hall II", "Hall III", "Hall IV", "Hall V", "Hall VI", "Hall VII",
            "Hall VIII", "Hall IX", "UG Hall X", "Jockey Club PG Hall", OFF_CAMPUS);

    private ResidenceHalls() { }
}

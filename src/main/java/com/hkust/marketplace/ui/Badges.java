package com.hkust.marketplace.ui;

import com.hkust.marketplace.models.*;
import javafx.scene.control.Label;

/** Coloured status badges shared by all portals. */
public final class Badges {
    private Badges() { }

    public static Label of(String text, String colour) {
        Label l = new Label(text);
        l.getStyleClass().addAll("badge", "badge-" + colour);
        return l;
    }

    public static Label listing(ListingStatus s) {
        return of(s.label(), switch (s) {
            case LIVE -> "live";
            case PENDING_REVIEW -> "pending";
            case REJECTED, REMOVED, DELETED -> "rejected";
            case RESERVED, LENT -> "reserved";
            case SOLD, GIVEN -> "sold";
        });
    }

    public static Label request(RequestStatus s) {
        return of(s.label(), switch (s) {
            case PENDING -> "pending";
            case COUNTERED -> "reserved";
            case ACCEPTED -> "live";
            case DECLINED, CANCELLED -> "rejected";
        });
    }

    public static Label deal(DealStatus s) {
        return of(s.label(), switch (s) {
            case IN_PROGRESS -> "reserved";
            case COMPLETED, RETURNED, AUTO_RETURNED -> "live";
            case CANCELLED -> "rejected";
        });
    }

    public static Label type(ListingType t) {
        return of(t.label(), switch (t) {
            case SELL -> "sold";
            case LEND -> "pending";
            case GIVEAWAY -> "live";
        });
    }

    public static Label category(NotificationCategory c) {
        return of(c.label(), "neutral");
    }
}

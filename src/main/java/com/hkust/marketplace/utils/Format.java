package com.hkust.marketplace.utils;

import com.hkust.marketplace.models.Listing;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalDouble;

/** Shared display formatting so all portals show money, dates and durations the same way. */
public final class Format {
    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy");
    public static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm");
    public static final DateTimeFormatter DATE_TIME_SECONDS = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm:ss");

    private Format() { }

    /** "HK$ 180" or "HK$ 180.50". */
    public static String money(BigDecimal amount) {
        if (amount == null) return "—";
        BigDecimal a = amount.setScale(2, RoundingMode.HALF_UP);
        return "HK$ " + (a.stripTrailingZeros().scale() <= 0 ? a.setScale(0, RoundingMode.UNNECESSARY).toPlainString()
                : a.toPlainString());
    }

    public static String date(LocalDateTime t) { return t == null ? "—" : t.format(DATE); }
    public static String dateTime(LocalDateTime t) { return t == null ? "—" : t.format(DATE_TIME); }
    public static String dateTimeSeconds(LocalDateTime t) { return t == null ? "—" : t.format(DATE_TIME_SECONDS); }

    /** "14 days", "2 hours 30 minutes", "5 seconds". */
    public static String duration(Duration d) {
        if (d == null) return "—";
        long s = d.getSeconds();
        List<String> parts = new ArrayList<>();
        long days = s / 86_400, hours = s % 86_400 / 3600, minutes = s % 3600 / 60, seconds = s % 60;
        if (days > 0) parts.add(plural(days, "day"));
        if (hours > 0) parts.add(plural(hours, "hour"));
        if (minutes > 0) parts.add(plural(minutes, "minute"));
        if (seconds > 0 || parts.isEmpty()) parts.add(plural(seconds, "second"));
        return String.join(" ", parts.subList(0, Math.min(2, parts.size())));
    }

    /** "★★★★☆" for a 1–5 rating. */
    public static String stars(int n) {
        return "★".repeat(n) + "☆".repeat(5 - n);
    }

    /** "4.5 ★ (2 ratings)" or "No ratings yet". */
    public static String rating(OptionalDouble average, long count) {
        return average.isPresent()
                ? String.format("%.1f ★ (%d rating%s)", average.getAsDouble(), count, count == 1 ? "" : "s")
                : "No ratings yet";
    }

    /** What a listing asks for: its price, its maximum lending duration, or "free". */
    public static String terms(Listing l) {
        return switch (l.getListingType()) {
            case SELL -> money(l.getPrice());
            case LEND -> "lend up to " + duration(l.getLendingDuration());
            case GIVEAWAY -> "free";
        };
    }

    /** "Full Name (@username)". */
    public static String person(String displayName, String username) {
        return displayName + " (@" + username + ")";
    }

    /** "1 listing", "3 listings": a count with its unit, plural when it is not one. */
    public static String plural(long n, String unit) {
        return n + " " + unit + (n == 1 ? "" : "s");
    }
}

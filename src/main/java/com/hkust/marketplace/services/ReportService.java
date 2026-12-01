package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;
import com.hkust.marketplace.utils.AppConfig;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Buyers report listings (Task 1.4); the Admin dismisses reports or removes the listing (Task 3.7). */
public final class ReportService {
    private final Services s;

    ReportService(Services s) { this.s = s; }

    public ListingReport report(Session buyer, String listingId, String reason) {
        List<String> errors = new ArrayList<>();
        String why = Validate.required(errors, reason, "A reason", AppConfig.REASON_MAX);
        return s.store.write(() -> {
            Buyer me = s.guard.requireBuyer(buyer);
            Listing l = s.store.listings().get(listingId);
            if (l == null || l.getStatus() == ListingStatus.DELETED || l.getStatus() == ListingStatus.REMOVED) {
                throw new ServiceException("This listing is no longer available.");
            }
            boolean already = s.store.reports().values().stream()
                    .anyMatch(r -> r.getListingId().equals(listingId) && r.getReporterUsername().equals(me.getUsername()));
            if (already) throw new ServiceException("You have already reported this listing.");
            Validate.throwIfAny(errors);
            ListingReport r = new ListingReport(s.store.nextId("P"), listingId, me.getUsername(), why, s.now());
            s.store.reports().put(r.getId(), r);
            s.notifications().sendToAdmins(NotificationCategory.REPORT, "Listing reported",
                    "\"" + l.getTitle() + "\" was reported by @" + me.getUsername() + ": " + why, RelatedType.LISTING, listingId);
            return r;
        });
    }

    /** True if the buyer has already reported the listing (UC-B04 A2: a listing is reported once per buyer). */
    public boolean hasReported(Session buyer, String listingId) {
        return s.store.read(() -> {
            Buyer me = s.guard.requireBuyer(buyer);
            return s.store.reports().values().stream()
                    .anyMatch(r -> r.getListingId().equals(listingId) && r.getReporterUsername().equals(me.getUsername()));
        });
    }

    /** Open reports on the listing, oldest first, each with its reporter and reason (UC-A07 S4). */
    public List<ListingReport> openReports(Session admin, String listingId) {
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            return s.store.reports().values().stream()
                    .filter(r -> r.getListingId().equals(listingId) && r.getStatus() == ReportStatus.OPEN)
                    .sorted(Comparator.comparing(ListingReport::getReportedAt)).toList();
        });
    }

    public long openReportCount(Session admin, String listingId) {
        return openReports(admin, listingId).size();
    }

    /** Number of open reports per listing id; listings without open reports are left out. */
    public Map<String, Long> openReportCounts(Session admin) {
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            return s.store.reports().values().stream()
                    .filter(r -> r.getStatus() == ReportStatus.OPEN)
                    .collect(Collectors.groupingBy(ListingReport::getListingId, Collectors.counting()));
        });
    }

    /** Every report on the listing whatever its status, newest first (its moderation history). */
    public List<ListingReport> history(Session admin, String listingId) {
        return s.store.read(() -> {
            s.guard.requireAdmin(admin);
            return s.store.reports().values().stream()
                    .filter(r -> r.getListingId().equals(listingId))
                    .sorted(Comparator.comparing(ListingReport::getReportedAt).reversed()).toList();
        });
    }

    /**
     * Dismisses the open reports on a listing (the Admin found nothing wrong); the listing stays
     * as it is. Returns how many reports were dismissed.
     */
    public int dismiss(Session admin, String listingId) {
        return s.store.write(() -> {
            s.guard.requireAdmin(admin);
            List<ListingReport> open = s.store.reports().values().stream()
                    .filter(r -> r.getListingId().equals(listingId) && r.getStatus() == ReportStatus.OPEN)
                    .toList();
            if (open.isEmpty()) throw new ServiceException("This listing has no open reports.");
            open.forEach(r -> r.setStatus(ReportStatus.DISMISSED));
            return open.size();
        });
    }

    /** Open reports on the listing (inside a read or write; no access check). */
    long openCount(String listingId) {
        return s.store.reports().values().stream()
                .filter(r -> r.getListingId().equals(listingId) && r.getStatus() == ReportStatus.OPEN)
                .count();
    }

    /** Marks open reports resolved when the listing is removed (inside a write). */
    void resolveAll(String listingId) {
        s.store.reports().values().stream()
                .filter(r -> r.getListingId().equals(listingId) && r.getStatus() == ReportStatus.OPEN)
                .forEach(r -> r.setStatus(ReportStatus.RESOLVED));
    }
}

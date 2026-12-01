package com.hkust.marketplace.models;

import java.time.LocalDateTime;

/** A buyer's report of an inappropriate listing (Task 1.4), moderated by the Admin (Task 3.7). */
public class ListingReport {
    private final String id;
    private final String listingId;
    private final String reporterUsername;
    private final String reason;
    private final LocalDateTime reportedAt;
    private ReportStatus status = ReportStatus.OPEN;

    public ListingReport(String id, String listingId, String reporterUsername, String reason,
                         LocalDateTime reportedAt) {
        this.id = id;
        this.listingId = listingId;
        this.reporterUsername = reporterUsername;
        this.reason = reason;
        this.reportedAt = reportedAt;
    }

    public String getId() { return id; }
    public String getListingId() { return listingId; }
    public String getReporterUsername() { return reporterUsername; }
    public String getReason() { return reason; }
    public LocalDateTime getReportedAt() { return reportedAt; }
    public ReportStatus getStatus() { return status; }
    public void setStatus(ReportStatus status) { this.status = status; }
}

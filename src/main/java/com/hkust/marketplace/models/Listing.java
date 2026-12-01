package com.hkust.marketplace.models;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A listing posted by a seller (Task 2.3). price is set only for SELL listings and
 * lendingDuration only for LEND listings. Up to six photos; the first is the thumbnail.
 */
public class Listing {
    private final String id;
    private final String sellerUsername;
    private ListingType listingType;
    private String title;
    private String description;
    private Category category;
    private ItemCondition condition;
    private BigDecimal price;
    private Duration lendingDuration;
    private MeetupLocation meetupLocation;
    private ListingStatus status = ListingStatus.PENDING_REVIEW;
    private LocalDateTime submittedAt;
    private LocalDateTime postedAt;
    private String rejectionReason;
    private String removalReason;
    private int viewCount;
    private ArrayList<Photo> photos = new ArrayList<>();

    public Listing(String id, String sellerUsername) {
        this.id = id;
        this.sellerUsername = sellerUsername;
    }

    public String getId() { return id; }
    public String getSellerUsername() { return sellerUsername; }
    public ListingType getListingType() { return listingType; }
    public void setListingType(ListingType listingType) { this.listingType = listingType; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public Category getCategory() { return category; }
    public void setCategory(Category category) { this.category = category; }
    public ItemCondition getCondition() { return condition; }
    public void setCondition(ItemCondition condition) { this.condition = condition; }
    public BigDecimal getPrice() { return price; }
    public void setPrice(BigDecimal price) { this.price = price; }
    public Duration getLendingDuration() { return lendingDuration; }
    public void setLendingDuration(Duration lendingDuration) { this.lendingDuration = lendingDuration; }
    public MeetupLocation getMeetupLocation() { return meetupLocation; }
    public void setMeetupLocation(MeetupLocation meetupLocation) { this.meetupLocation = meetupLocation; }
    public ListingStatus getStatus() { return status; }
    public void setStatus(ListingStatus status) { this.status = status; }
    public LocalDateTime getSubmittedAt() { return submittedAt; }
    public void setSubmittedAt(LocalDateTime submittedAt) { this.submittedAt = submittedAt; }
    /** When the Admin approved the listing (null while it has never been live). */
    public LocalDateTime getPostedAt() { return postedAt; }
    public void setPostedAt(LocalDateTime postedAt) { this.postedAt = postedAt; }
    public String getRejectionReason() { return rejectionReason; }
    public void setRejectionReason(String rejectionReason) { this.rejectionReason = rejectionReason; }
    public String getRemovalReason() { return removalReason; }
    public void setRemovalReason(String removalReason) { this.removalReason = removalReason; }
    public int getViewCount() { return viewCount; }
    public void incrementViewCount() { viewCount++; }
    /** The count as the database holds it; a buyer opening the listing counts with {@link #incrementViewCount()}. */
    public void setViewCount(int viewCount) { this.viewCount = viewCount; }
    public List<Photo> getPhotos() { return List.copyOf(photos); }
    public void setPhotos(List<Photo> photos) { this.photos = new ArrayList<>(photos); }

    public Optional<Photo> getThumbnail() { return photos.stream().findFirst(); }

    @Override public String toString() { return title + " [" + id + "]"; }
}

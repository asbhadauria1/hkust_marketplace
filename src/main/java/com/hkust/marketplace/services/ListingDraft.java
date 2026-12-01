package com.hkust.marketplace.services;

import com.hkust.marketplace.models.Category;
import com.hkust.marketplace.models.ItemCondition;
import com.hkust.marketplace.models.ListingType;
import com.hkust.marketplace.models.MeetupLocation;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

/**
 * The listing form's values (UC-S09 Enter Listing Details), used to create or modify a listing
 * by a seller (Task 2.3/2.4) or the Admin (Task 3.7). price is used only for SELL and
 * lendingDuration only for LEND. photos are image files in display order (first = thumbnail).
 */
public record ListingDraft(ListingType type, String title, String description, Category category,
                           ItemCondition condition, BigDecimal price, Duration lendingDuration,
                           MeetupLocation meetupLocation, List<Path> photos) { }

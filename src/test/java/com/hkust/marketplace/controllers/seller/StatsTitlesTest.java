package com.hkust.marketplace.controllers.seller;

import com.hkust.marketplace.models.ListingStatus;
import com.hkust.marketplace.services.StatsService.ListingStats;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Known issue 3 of the shared core: listings with similar or equal titles must keep their own bars. */
class StatsTitlesTest {
    private static ListingStats listing(String title) {
        return new ListingStats(title, title, ListingStatus.LIVE, 1, 0, 0, 0, 0);
    }

    @Test
    void everyListingKeepsItsOwnFullTitle() {
        List<ListingStats> listings = List.of(listing("Calculus Textbook (Stewart, 8th ed.)"),
                listing("Calculus Textbook (Stewart, 7th ed.)"), listing("Desk lamp"), listing("Desk lamp"),
                listing("Desk lamp (2)"));
        assertEquals(List.of("Calculus Textbook (Stewart, 8th ed.)", "Calculus Textbook (Stewart, 7th ed.)",
                "Desk lamp", "Desk lamp (2)", "Desk lamp (2) (2)"), SellerStatsView.uniqueTitles(listings));
    }
}

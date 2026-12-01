package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.Session;

import java.util.*;

/** Seller statistics (Task 2.8). */
public final class StatsService {
    private final Services s;

    StatsService(Services s) { this.s = s; }

    /** Figures for one listing. */
    public record ListingStats(String listingId, String title, ListingStatus status, int views, long offers,
                               long borrowRequests, long claims, long finishedDeals) {
        public long requests() { return offers + borrowRequests + claims; }
        public boolean hasActivity() { return views > 0 || requests() > 0 || finishedDeals > 0; }
    }

    /** Totals over all of the seller's (non-deleted) listings. */
    public record SellerStats(int listings, long views, long offers, long borrowRequests, long claims,
                              long finishedDeals, Map<DealType, Long> finishedByType, OptionalDouble averageRating,
                              long ratingCount, List<ListingStats> perListing) {
        public long requests() { return offers + borrowRequests + claims; }
        public boolean hasActivity() { return views > 0 || requests() > 0 || finishedDeals > 0; }
    }

    public SellerStats forSeller(Session seller) {
        return s.store.read(() -> {
            Seller me = s.guard.requireSeller(seller);
            List<Listing> mine = s.store.listings().values().stream()
                    .filter(l -> l.getSellerUsername().equals(me.getUsername()) && l.getStatus() != ListingStatus.DELETED)
                    .toList();
            List<ListingStats> per = mine.stream().map(this::statsFor).toList();
            Map<DealType, Long> byType = new EnumMap<>(DealType.class);
            for (DealType t : DealType.values()) byType.put(t, 0L);
            s.store.deals().values().stream()
                    .filter(d -> d.getSellerUsername().equals(me.getUsername()) && d.getStatus().isFinished())
                    .forEach(d -> byType.merge(d.getDealType(), 1L, Long::sum));
            return new SellerStats(mine.size(),
                    per.stream().mapToLong(ListingStats::views).sum(),
                    per.stream().mapToLong(ListingStats::offers).sum(),
                    per.stream().mapToLong(ListingStats::borrowRequests).sum(),
                    per.stream().mapToLong(ListingStats::claims).sum(),
                    byType.values().stream().mapToLong(Long::longValue).sum(),
                    byType,
                    s.reviews().averageRating(me.getUsername()),
                    s.reviews().ratingCount(me.getUsername()),
                    per);
        });
    }

    private ListingStats statsFor(Listing l) {
        List<DealRequest> reqs = s.store.requests().values().stream().filter(r -> r.getListingId().equals(l.getId())).toList();
        long finished = s.store.deals().values().stream()
                .filter(d -> d.getListingId().equals(l.getId()) && d.getStatus().isFinished()).count();
        return new ListingStats(l.getId(), l.getTitle(), l.getStatus(), l.getViewCount(),
                reqs.stream().filter(r -> r instanceof Offer).count(),
                reqs.stream().filter(r -> r instanceof BorrowRequest).count(),
                reqs.stream().filter(r -> r instanceof Claim).count(), finished);
    }
}

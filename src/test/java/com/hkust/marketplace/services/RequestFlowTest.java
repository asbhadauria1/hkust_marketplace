package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.junit.jupiter.api.Assertions.*;

class RequestFlowTest {
    final TestWorld w = new TestWorld();

    @Test
    void acceptingAnOfferReservesTheListingAndDeclinesTheOthers() {
        Listing l = w.liveListing(ListingType.SELL);
        Offer a = w.svc.requests().submitOffer(w.buyer, l.getId(), new BigDecimal("80"), "pls");
        Offer b = w.svc.requests().submitOffer(w.buyer2, l.getId(), new BigDecimal("85"), null);
        assertEquals(2, w.notificationsFor(w.seller, "New offer"));
        Deal d = w.svc.requests().accept(w.seller, b.getId());
        assertEquals(ListingStatus.RESERVED, l.getStatus());
        assertEquals(new BigDecimal("85.00"), d.getAgreedPrice());
        assertEquals(RequestStatus.DECLINED, a.getStatus());
        assertEquals(1, w.notificationsFor(w.buyer, "declined"));
        assertEquals(1, w.notificationsFor(w.buyer2, "accepted"));
        assertThrows(ServiceException.class, () -> w.svc.requests().accept(w.seller, a.getId()), "no longer pending");
        assertEquals(1, w.svc.deals().forBuyer(w.buyer2).size());
    }

    @Test
    void buyerCannotOpenTwoRequestsOrActOnUnavailableListings() {
        Listing l = w.liveListing(ListingType.SELL);
        w.svc.requests().submitOffer(w.buyer, l.getId(), new BigDecimal("80"), null);
        assertThrows(ServiceException.class, () -> w.svc.requests().submitOffer(w.buyer, l.getId(), new BigDecimal("81"), null));
        assertThrows(ServiceException.class, () -> w.svc.requests().submitClaim(w.buyer2, l.getId()), "wrong type");
        Listing pending = w.svc.listings().create(w.seller, TestWorld.draft(ListingType.SELL));
        assertThrows(ServiceException.class, () -> w.svc.requests().submitOffer(w.buyer, pending.getId(), BigDecimal.TEN, null));
        assertThrows(ValidationException.class, () -> w.svc.requests().submitOffer(w.buyer2, l.getId(), BigDecimal.ZERO, null));
    }

    @Test
    void acceptAfterAdminRemovalIsRefused() {
        Listing l = w.liveListing(ListingType.SELL);
        Offer o = w.svc.requests().submitOffer(w.buyer, l.getId(), new BigDecimal("80"), null);
        w.svc.listings().remove(w.admin, l.getId(), "Prohibited item");
        assertThrows(ServiceException.class, () -> w.svc.requests().accept(w.seller, o.getId()));
        assertEquals(RequestStatus.CANCELLED, o.getStatus());
        assertEquals(1, w.notificationsFor(w.buyer, "cancelled"));
        assertEquals(0, w.notificationsFor(w.buyer2, "cancelled"), "only affected buyers are notified");
    }

    @Test
    void counterOfferAcceptedByBuyerCreatesDealAtCounterPrice() {
        Listing l = w.liveListing(ListingType.SELL);
        Offer o = w.svc.requests().submitOffer(w.buyer, l.getId(), new BigDecimal("60"), null);
        assertThrows(ValidationException.class, () -> w.svc.requests().counterOffer(w.seller, o.getId(), new BigDecimal("-5"), null));
        w.svc.requests().counterOffer(w.seller, o.getId(), new BigDecimal("75"), "Meet halfway?");
        assertEquals(RequestStatus.COUNTERED, o.getStatus());
        assertThrows(ServiceException.class, () -> w.svc.requests().accept(w.seller, o.getId()), "waiting for buyer");
        Deal d = w.svc.requests().respondToCounter(w.buyer, o.getId(), true).orElseThrow();
        assertEquals(new BigDecimal("75.00"), d.getAgreedPrice());
        assertEquals(ListingStatus.RESERVED, l.getStatus());
        assertEquals(1, w.notificationsFor(w.seller, "Counter-offer accepted"));
    }

    @Test
    void claimsCanOnlyBeAcceptedOrDeclined() {
        Listing l = w.liveListing(ListingType.GIVEAWAY);
        Claim c = w.svc.requests().submitClaim(w.buyer, l.getId());
        assertThrows(ServiceException.class, () -> w.svc.requests().counterOffer(w.seller, c.getId(), BigDecimal.ONE, null));
        assertEquals("Claim Pending", w.svc.listings().availability(l));
        assertThrows(ServiceException.class, () -> w.svc.requests().submitClaim(w.buyer2, l.getId()), "first claim wins");
        w.svc.requests().decline(w.seller, c.getId());
        assertEquals("Available", w.svc.listings().availability(l));
        w.svc.requests().submitClaim(w.buyer2, l.getId());
    }

    @Test
    void twoBuyersClaimingAtOnceOnlyOneSucceeds() throws Exception {
        Listing l = w.liveListing(ListingType.GIVEAWAY);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (var buyer : List.of(w.buyer, w.buyer2)) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    w.svc.requests().submitClaim(buyer, l.getId());
                    return true;
                } catch (ServiceException e) {
                    return false;
                }
            }));
        }
        start.countDown();
        int ok = 0;
        for (Future<Boolean> f : results) if (f.get(5, TimeUnit.SECONDS)) ok++;
        pool.shutdown();
        assertEquals(1, ok);
        assertEquals(1, w.svc.requests().forSeller(w.seller, true).size());
    }

    /** Runs every task at the same moment on its own thread and returns what each returned. */
    private static List<String> allAtOnce(List<Callable<String>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<String>> futures = new ArrayList<>();
            for (Callable<String> task : tasks) futures.add(pool.submit(() -> {
                start.await();
                return task.call();
            }));
            start.countDown();
            List<String> results = new ArrayList<>();
            for (Future<String> f : futures) results.add(f.get(10, TimeUnit.SECONDS));
            return results;
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void ofEightBuyersClaimingAtTheSameMomentOnlyTheFirstSucceeds() throws Exception {
        Listing lamp = w.liveListing(ListingType.GIVEAWAY);
        List<Callable<String>> claims = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            var buyer = w.register(UserRole.BUYER, "claimer" + i, "Claimer " + i);
            claims.add(() -> {
                try {
                    w.svc.requests().submitClaim(buyer, lamp.getId());
                    return "claimed";
                } catch (ServiceException e) {
                    return e.getMessage();
                }
            });
        }
        List<String> results = allAtOnce(claims);
        assertEquals(1, results.stream().filter("claimed"::equals).count(), results.toString());
        assertEquals(7, results.stream().filter("Sorry, this listing is no longer available."::equals).count());
        assertEquals(1, w.svc.requests().forSeller(w.seller, true).size(), "one claim was recorded");
        assertEquals("Claim Pending", w.svc.listings().availability(lamp));
    }

    @Test
    void acceptingTwoOffersOnOneListingAtTheSameMomentMakesOneDeal() throws Exception {
        Listing l = w.liveListing(ListingType.SELL);
        Offer first = w.svc.requests().submitOffer(w.buyer, l.getId(), new BigDecimal("90"), null);
        Offer second = w.svc.requests().submitOffer(w.buyer2, l.getId(), new BigDecimal("95"), null);
        // The seller accepts both at once, say from two windows.
        List<Callable<String>> accepts = new ArrayList<>();
        for (Offer o : List.of(first, second)) accepts.add(() -> {
            try {
                w.svc.requests().accept(w.seller, o.getId());
                return "accepted";
            } catch (ServiceException e) {
                return e.getMessage();
            }
        });
        List<String> results = allAtOnce(accepts);
        assertEquals(1, results.stream().filter("accepted"::equals).count(), results.toString());
        assertTrue(results.contains("This request is no longer pending (it is declined)."), results.toString());
        assertEquals(1, w.svc.deals().forSeller(w.seller).size(), "one deal, not two");
        assertEquals(ListingStatus.RESERVED, w.svc.listings().get(w.seller, l.getId()).getStatus());
    }

    @Test
    void borrowPeriodRules() {
        Listing l = w.liveListing(ListingType.LEND); // lending duration 7 days
        LocalDateTime now = w.now();
        assertThrows(ValidationException.class, () -> w.svc.requests().submitBorrow(w.buyer, l.getId(), now.minusDays(1), now.plusDays(1), null));
        assertThrows(ValidationException.class, () -> w.svc.requests().submitBorrow(w.buyer, l.getId(), now, now.plusSeconds(3), null));
        assertThrows(ValidationException.class, () -> w.svc.requests().submitBorrow(w.buyer, l.getId(), now, now.plusDays(8), null));
        assertThrows(ValidationException.class, () -> w.svc.requests().submitBorrow(w.buyer, l.getId(), now.plusHours(2), now.plusHours(1), null));
        BorrowRequest r = w.svc.requests().submitBorrow(w.buyer, l.getId(), now, now.plusSeconds(5), null);
        assertThrows(ValidationException.class, () -> w.svc.requests().counterBorrow(w.seller, r.getId(), now, now.plusDays(30), null));
        Deal d = w.svc.requests().accept(w.seller, r.getId());
        assertEquals(ListingStatus.LENT, l.getStatus());
        assertEquals(now.plusSeconds(5), d.getDueDate());
    }
}

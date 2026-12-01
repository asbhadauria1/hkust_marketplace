package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.security.AccessDeniedException;
import com.hkust.marketplace.store.DataStore;
import com.hkust.marketplace.utils.AppConfig;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;

import static org.junit.jupiter.api.Assertions.*;

class ChatAndPersistenceTest {
    final TestWorld w = new TestWorld();

    @Test
    void buyerAndSellerShareOneSearchableThread() {
        Listing l = w.liveListing(ListingType.SELL);
        ChatThread t = w.svc.chat().openThread(w.buyer, l.getId());
        assertEquals(t.getId(), w.svc.chat().openThread(w.buyer, l.getId()).getId(), "one thread per buyer per listing");
        w.svc.chat().send(w.buyer, t.getId(), "Is the lamp still available?");
        w.svc.chat().sendOffer(w.buyer, t.getId(), new BigDecimal("70"), "cash");
        assertThrows(ValidationException.class, () -> w.svc.chat().send(w.seller, t.getId(), "   "));
        w.svc.chat().send(w.seller, t.getId(), "Yes, lamp is here");

        assertEquals(2, w.svc.chat().threads(w.seller).get(0).unread(), "two unread from the buyer");
        assertEquals(3, w.svc.chat().messages(w.seller, t.getId()).size());
        assertEquals(0, w.svc.chat().threads(w.seller).get(0).unread());
        assertEquals(2, w.svc.chat().search(w.seller, null, "LAMP").size());
        assertEquals(1, w.svc.requests().forSeller(w.seller, true).size(), "formal offer is also a request");
        assertTrue(w.svc.chat().messages(w.seller, t.getId()).get(1).isFormalOffer());
        assertThrows(AccessDeniedException.class, () -> w.svc.chat().messages(w.buyer2, t.getId()));
    }

    @Test
    void sellerOpensChatLinkedToARequest() {
        Listing l = w.liveListing(ListingType.GIVEAWAY);
        Claim c = w.svc.requests().submitClaim(w.buyer, l.getId());
        ChatThread t = w.svc.chat().threadForRequest(w.seller, c.getId());
        assertEquals("bea", t.getBuyerUsername());
        assertThrows(AccessDeniedException.class, () -> w.svc.chat().threadForRequest(w.seller2, c.getId()));
    }

    @Test
    void dataSurvivesARestart() throws Exception {
        Path file = Files.createTempDirectory("store").resolve(AppConfig.DATABASE_FILE);
        DataStore first = DataStore.open(file, Clock.systemDefaultZone());
        Services a = new Services(first, file.resolveSibling("photos"));
        var seller = a.auth().login("charlie", "Password1!", UserRole.SELLER);
        Listing created = a.listings().create(seller, TestWorld.draft(ListingType.GIVEAWAY));

        Services b = new Services(DataStore.open(file, Clock.systemDefaultZone()), file.resolveSibling("photos"));
        var again = b.auth().login("charlie", "Password1!", UserRole.SELLER);
        assertTrue(b.listings().myListings(again).stream().anyMatch(l -> l.getId().equals(created.getId())));
        assertTrue(Files.readString(file, java.nio.charset.StandardCharsets.ISO_8859_1).indexOf("Password1!") < 0,
                "no plain-text passwords on disk");
    }

    @Test
    void unreadableDataFileIsBackedUpAndReseeded() throws Exception {
        Path file = Files.createTempDirectory("store").resolve(AppConfig.DATABASE_FILE);
        Files.writeString(file, "not a database");
        Services s = new Services(DataStore.open(file, Clock.systemDefaultZone()), file.resolveSibling("photos"));
        assertNotNull(s.auth().login("admin@ust.hk", "Admin@1234", UserRole.ADMIN));
        assertEquals("not a database", Files.readString(file.resolveSibling(AppConfig.DATABASE_FILE + ".bak")),
                "the file is kept, set aside");
    }

    @Test
    void sellerSeesTheChatOfARequestBeforeAnyMessage() {
        Listing l = w.liveListing(ListingType.SELL);
        Offer offer = w.svc.requests().submitOffer(w.buyer, l.getId(), new BigDecimal("80"), null);
        ChatThread t = w.svc.chat().threadForRequest(w.seller, offer.getId());
        assertTrue(w.svc.chat().threads(w.seller).stream().anyMatch(s -> s.thread().getId().equals(t.getId())),
                "listed as soon as the seller opens it from the request");

        ChatThread idle = w.svc.chat().openThread(w.buyer2, l.getId()); // no request, no message
        assertTrue(w.svc.chat().threads(w.seller).stream().noneMatch(s -> s.thread().getId().equals(idle.getId())),
                "a buyer who only opened the chat does not clutter the seller's list");
    }
}

package com.hkust.marketplace.services;

import com.hkust.marketplace.models.*;
import com.hkust.marketplace.utils.AppConfig;
import com.hkust.marketplace.utils.Format;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.RandomAccessFile;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The listing form's rules (Task 2.3), who can see a listing and its availability text
 * (Tasks 1.3, 1.4), the Admin's edits (Tasks 3.2, 3.7) and how listing photos are stored.
 */
class ListingAndPhotoRulesTest {
    final TestWorld w = new TestWorld();

    @TempDir
    Path tmp;

    private static ListingDraft draft(ListingType type, BigDecimal price, Duration lending) {
        return new ListingDraft(type, "Lamp", "A lamp", Category.FURNITURE, ItemCondition.USED, price, lending,
                MeetupLocation.LIBRARY, List.of());
    }

    @Test
    void anEmptyFormListsEveryMissingField() {
        List<String> errors = ListingService.validate(new ListingDraft(null, " ", null, null, null, null, null, null, null));
        assertEquals(List.of("Listing type is required.", "Item name is required.", "Description is required.",
                "Category is required.", "Condition is required.", "Meet-up location is required."), errors);
    }

    @Test
    void lendingDurationsAndPricesHaveLimits() {
        assertEquals(List.of("Lending duration is required."), ListingService.validate(draft(ListingType.LEND, null, null)));
        assertTrue(ListingService.validate(draft(ListingType.LEND, null, Duration.ofSeconds(1))).get(0)
                .startsWith("Lending duration must be at least"));
        assertTrue(ListingService.validate(draft(ListingType.LEND, null, Duration.ofDays(400))).get(0)
                .startsWith("Lending duration cannot exceed"));
        assertEquals(List.of("Price can have at most two decimal places."),
                ListingService.validate(draft(ListingType.SELL, new BigDecimal("1.234"), null)));
        assertEquals(List.of("Price cannot exceed HK$ " + AppConfig.MAX_PRICE + "."),
                ListingService.validate(draft(ListingType.SELL, new BigDecimal("2000000"), null)));
        assertTrue(ListingService.validate(draft(ListingType.GIVEAWAY, null, null)).isEmpty(), "a giveaway needs neither");
    }

    @Test
    void photosMustBeImagesThatExistAndAreAtMostFiveMegabytes() throws Exception {
        Path text = Files.writeString(tmp.resolve("notes.txt"), "hello");
        Path big = tmp.resolve("big.png");
        try (RandomAccessFile f = new RandomAccessFile(big.toFile(), "rw")) {
            f.setLength(AppConfig.MAX_PHOTO_BYTES + 1);
        }
        Path missing = tmp.resolve("missing.jpg");
        List<String> errors = new ArrayList<>();
        PhotoStorage.validate(errors, List.of(text, big, missing));
        assertEquals(3, errors.size(), errors.toString());
        assertTrue(errors.get(0).contains("is not a JPG or PNG image"), errors.get(0));
        assertTrue(errors.get(1).contains("larger than 5 MB"), errors.get(1));
        assertTrue(errors.get(2).contains("could not be found"), errors.get(2));
    }

    @Test
    void photosAreCopiedIntoTheListingsFolderOnceAndKeptWhenItIsEdited() throws Exception {
        Path png = Files.write(tmp.resolve("lamp.PNG"), new byte[]{1, 2, 3});
        Listing l = w.svc.listings().create(w.seller, new ListingDraft(ListingType.SELL, "Lamp", "A lamp", Category.FURNITURE,
                ItemCondition.USED, new BigDecimal("100"), null, MeetupLocation.LIBRARY, List.of(png)));
        Path stored = Path.of(l.getPhotos().get(0).getImageFile());
        assertTrue(Files.exists(stored));
        assertNotEquals(png.toAbsolutePath(), stored, "a copy in the listing's own folder");
        assertTrue(stored.toString().endsWith(".png"));
        if (stored.getFileSystem().supportedFileAttributeViews().contains("posix")) {
            assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(stored)),
                    "only the account running the app can read the copy");
            assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(stored.getParent())),
                    "nor list the listing's photo folder");
        }

        Listing edited = w.svc.listings().update(w.seller, l.getId(), new ListingDraft(ListingType.SELL, "Lamp", "A desk lamp",
                Category.FURNITURE, ItemCondition.USED, new BigDecimal("90"), null, MeetupLocation.LIBRARY, List.of(stored)));
        assertEquals(stored.toString(), edited.getPhotos().get(0).getImageFile(), "a stored photo is kept, not copied again");
        assertTrue(PhotoStorage.store(tmp, "L0", null).isEmpty());
    }

    @Test
    void whoCanSeeAListing() {
        Listing pending = w.svc.listings().create(w.seller, TestWorld.draft(ListingType.SELL));
        assertEquals(pending, w.svc.listings().get(w.seller, pending.getId()), "its seller");
        assertEquals(pending, w.svc.listings().get(w.admin, pending.getId()), "the admin");
        assertThrows(ServiceException.class, () -> w.svc.listings().get(w.seller2, pending.getId()), "another seller");
        assertThrows(ServiceException.class, () -> w.svc.listings().get(w.buyer, pending.getId()), "not on the marketplace yet");
        assertThrows(ServiceException.class, () -> w.svc.listings().get(w.buyer, "L0"));
        assertEquals("—", w.svc.listings().title("L0"));
        w.svc.listings().recordView(w.buyer, "L0"); // an unknown listing is ignored
        w.svc.listings().approve(w.admin, pending.getId());
        assertEquals("This submission is no longer pending review.",
                assertThrows(ServiceException.class, () -> w.svc.listings().approve(w.admin, pending.getId())).getMessage());
    }

    @Test
    void theAvailabilityTextFollowsTheListing() {
        Listing gift = w.liveListing(ListingType.GIVEAWAY);
        assertEquals("Available", w.svc.listings().availability(gift));
        Claim c = w.svc.requests().submitClaim(w.buyer, gift.getId());
        assertEquals("Claim Pending", w.svc.listings().availability(gift));
        assertFalse(w.svc.listings().isAvailable(gift));
        w.svc.requests().accept(w.seller, c.getId());
        assertEquals("Reserved", w.svc.listings().availability(gift));

        Listing tent = w.liveListing(ListingType.LEND);
        BorrowRequest r = w.svc.requests().submitBorrow(w.buyer, tent.getId(), w.now(), w.now().plusDays(1), null);
        Deal d = w.svc.requests().accept(w.seller, r.getId());
        assertEquals("Lent until " + Format.dateTimeSeconds(d.getDueDate()), w.svc.listings().availability(tent));

        Listing sale = w.liveListing(ListingType.SELL);
        assertTrue(w.svc.listings().isAvailable(sale));
        w.svc.users().setActive(w.admin, "sam", false);
        assertFalse(w.svc.listings().isAvailable(sale), "an inactive seller's listing");
    }

    @Test
    void theAdminCannotChangeTheTypeOnceADealExistsOrEditADeletedListing() {
        Listing gift = w.liveListing(ListingType.GIVEAWAY);
        w.svc.requests().accept(w.seller, w.svc.requests().submitClaim(w.buyer, gift.getId()).getId());
        assertEquals("The listing type cannot be changed once a deal exists.", assertThrows(ServiceException.class,
                () -> w.svc.listings().adminUpdate(w.admin, gift.getId(), TestWorld.draft(ListingType.SELL))).getMessage());

        Listing deleted = w.svc.listings().create(w.seller, TestWorld.draft(ListingType.SELL));
        w.svc.listings().delete(w.seller, deleted.getId());
        assertEquals("This listing no longer exists.", assertThrows(ServiceException.class,
                () -> w.svc.listings().adminUpdate(w.admin, deleted.getId(), TestWorld.draft(ListingType.SELL))).getMessage());
        assertEquals("This listing has already been removed.", assertThrows(ServiceException.class,
                () -> w.svc.listings().remove(w.admin, deleted.getId(), "Spam")).getMessage());
    }
}

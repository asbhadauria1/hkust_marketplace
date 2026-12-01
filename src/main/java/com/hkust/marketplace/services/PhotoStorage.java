package com.hkust.marketplace.services;

import com.hkust.marketplace.models.Photo;
import com.hkust.marketplace.store.PrivateFiles;
import com.hkust.marketplace.utils.AppConfig;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Stream;

/** Validates listing photos and copies them into {@code <data folder>/photos/<listingId>/}. */
final class PhotoStorage {
    private PhotoStorage() { }

    static void validate(List<String> errors, List<Path> photos) {
        if (photos == null) return;
        if (photos.size() > AppConfig.MAX_PHOTOS) {
            errors.add("At most " + AppConfig.MAX_PHOTOS + " photos can be attached.");
        }
        for (Path p : photos) {
            String name = p.getFileName().toString().toLowerCase(Locale.ROOT);
            if (!(name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".png"))) {
                errors.add("\"" + p.getFileName() + "\" is not a JPG or PNG image.");
            } else if (!Files.isRegularFile(p)) {
                errors.add("Photo \"" + p.getFileName() + "\" could not be found.");
            } else {
                try {
                    if (Files.size(p) > AppConfig.MAX_PHOTO_BYTES) {
                        errors.add("\"" + p.getFileName() + "\" is larger than 5 MB.");
                    }
                } catch (IOException e) {
                    errors.add("Photo \"" + p.getFileName() + "\" could not be read.");
                }
            }
        }
    }

    /**
     * Copies new photos into the listing's folder (photos already there are kept) in the given
     * order. The folder and the copies are private to the account running the app (PrivateFiles).
     */
    static List<Photo> store(Path photoRoot, String listingId, List<Path> photos) {
        List<Photo> stored = new ArrayList<>();
        if (photos == null) return stored;
        Path dir = photoRoot.resolve(listingId).toAbsolutePath().normalize();
        try {
            PrivateFiles.createFolders(dir);
            int order = 1;
            for (Path p : photos) {
                Path src = p.toAbsolutePath().normalize();
                Path target = src;
                if (!src.startsWith(dir)) {
                    String name = src.getFileName().toString();
                    String ext = name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT);
                    target = dir.resolve("photo-" + UUID.randomUUID() + ext);
                    Files.copy(src, target, StandardCopyOption.REPLACE_EXISTING);
                    PrivateFiles.restrict(target);
                }
                stored.add(new Photo(target.toString(), order++));
            }
        } catch (IOException e) {
            throw new ServiceException("The photos could not be saved, so no changes were made. (" + e.getMessage() + ")");
        }
        return stored;
    }

    /**
     * Deletes every stored photo and listing folder under {@code photoRoot}, keeping the folder
     * itself (Clear all data, once no listing refers to them). A file that cannot be deleted is
     * left where it is: no record refers to it, so the app never shows it.
     */
    static void deleteAll(Path photoRoot) {
        if (photoRoot == null || !Files.isDirectory(photoRoot, LinkOption.NOFOLLOW_LINKS)) return;
        try (Stream<Path> found = Files.walk(photoRoot)) {
            for (Path p : found.sorted(Comparator.reverseOrder()).toList()) { // files before their folders
                if (p.equals(photoRoot)) continue;
                try {
                    Files.deleteIfExists(p);
                } catch (IOException e) {
                    System.err.println("[PhotoStorage] Could not delete " + p + ": " + e);
                }
            }
        } catch (IOException | UncheckedIOException e) {
            System.err.println("[PhotoStorage] Could not list the photos in " + photoRoot + ": " + e);
        }
    }
}

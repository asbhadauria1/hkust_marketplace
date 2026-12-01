package com.hkust.marketplace.store;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Set;

/**
 * Keeps the app's files private to the computer account that runs it.
 *
 * <p>Where the file system has POSIX permissions (macOS, Linux), the folders the app creates get
 * {@code rwx------} and its files {@code rw-------}: other accounts on the same computer, say on a
 * shared lab machine, cannot read the database (accounts, password hashes, listings, chats) or the
 * listing photos. SQLite gives the journal it keeps beside the database while saving the same
 * permissions as the database file. Folders that already exist are left as they are, since the
 * data folder may have been set to one the user shares on purpose ({@code -Dmarketplace.home}).
 * On Windows the files inherit the permissions of the user's profile folder, which already keep
 * other accounts out, so nothing is changed there.
 */
public final class PrivateFiles {
    private static final Set<PosixFilePermission> FILE = PosixFilePermissions.fromString("rw-------");
    private static final Set<PosixFilePermission> FOLDER = PosixFilePermissions.fromString("rwx------");

    private PrivateFiles() { }

    /** Creates the folder and its missing parents; the folders created here are private. */
    public static void createFolders(Path dir) throws IOException {
        if (posix(dir)) Files.createDirectories(dir, PosixFilePermissions.asFileAttribute(FOLDER));
        else Files.createDirectories(dir);
    }

    /**
     * Creates a new, empty file that only the account running the app can read and write. Throws
     * FileAlreadyExistsException if there is a file already.
     */
    public static void createFile(Path file) throws IOException {
        if (posix(file)) Files.createFile(file, PosixFilePermissions.asFileAttribute(FILE));
        else Files.createFile(file);
    }

    /**
     * Makes an existing file private: readable and writable by its owner only. A failure is logged
     * and otherwise ignored, since the file itself is fine; it is just less protected.
     */
    public static void restrict(Path file) {
        if (!posix(file)) return;
        try {
            Files.setPosixFilePermissions(file, FILE);
        } catch (IOException | UnsupportedOperationException e) {
            System.err.println("[PrivateFiles] Could not make " + file + " private: " + e);
        }
    }

    /** True where the file system has owner / group / others permissions. */
    static boolean posix(Path p) {
        return p.getFileSystem().supportedFileAttributeViews().contains("posix");
    }
}

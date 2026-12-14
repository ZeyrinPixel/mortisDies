package com.ersatzkei.mortisdies;

import com.ersatzkei.mortisdies.client.RewindHandler;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import javax.annotation.Nullable;
import net.minecraft.server.MinecraftServer;

public class WorldSnapshotManager {
    private static final String SNAPSHOT_DIR_NAME = "mortisdies_snapshot";
    private static final String COMPLETE_MARKER = ".complete";
    private static final String BASE_DIR_NAME = "base";
    private static final String COW_DIR_NAME = "cow"; //stores all cows in the world /s
    private static final String NEW_REGIONS_FILE = "new_regions.txt";
    private static final String SESSION_LOCK = "session.lock";
    private static final Set<String> EXCLUDED_WORLD_ENTRIES = Set.of(SESSION_LOCK, SNAPSHOT_DIR_NAME);

    private static final Object JOURNAL_LOCK = new Object();
    private static final AtomicBoolean PAUSE_JOURNAL = new AtomicBoolean(false);

    @Nullable
    private static Path activeWorldDir = null;
    private static final Set<String> BACKED_UP_REGIONS = new HashSet<>();
    private static final Set<String> CREATED_REGIONS = new HashSet<>();

    private static boolean isRegionFile(Path path) {
        Path fileName = path.getFileName();
        if (fileName == null) {
            return false;
        }
        String lower = fileName.toString().toLowerCase(Locale.ROOT);
        return lower.endsWith(".mca") || lower.endsWith(".mcc");
    }

    @Nullable
    private static String toRelativeKey(Path root, Path file) {
        Path normalized = file.toAbsolutePath().normalize();
        if (!normalized.startsWith(root) || normalized.equals(root)) {
            return null;
        }
        String rel = root.relativize(normalized).toString().replace('\\', '/');
        if (rel.equals(SNAPSHOT_DIR_NAME) || rel.startsWith(SNAPSHOT_DIR_NAME + "/")) {
            return null;
        }
        return rel;
    }

    private static boolean isUnchanged(BasicFileAttributes sourceAttrs, Path target) throws IOException {
        try {
            BasicFileAttributes targetAttrs = Files.readAttributes(target, BasicFileAttributes.class);
            return targetAttrs.isRegularFile() && sourceAttrs.size() == targetAttrs.size() && sourceAttrs.lastModifiedTime().equals(targetAttrs.lastModifiedTime());
        } catch (NoSuchFileException e) {
            return false;
        }
    }

    private static void copyTree(Path source, Path target, boolean skipRegionFiles) throws IOException {
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Files.createDirectories(target.resolve(source.relativize(dir)));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                if (skipRegionFiles && isRegionFile(file)) {
                    return FileVisitResult.CONTINUE;
                }
                Path dest = target.resolve(source.relativize(file));
                if (!isUnchanged(attrs, dest)) {
                    Files.copy(file, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void pruneRemoved(Path sourceDir, Path targetDir, Set<String> skipTopLevel, boolean skipRegionFiles) throws IOException {
        if (!Files.exists(targetDir)) {
            return;
        }
        Files.walkFileTree(targetDir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(targetDir) && targetDir.relativize(dir).getNameCount() == 1 && skipTopLevel.contains(dir.getFileName().toString())) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path relative = targetDir.relativize(file);
                if (relative.getNameCount() == 1 && skipTopLevel.contains(file.getFileName().toString())) {
                    return FileVisitResult.CONTINUE;
                }
                if (skipRegionFiles && isRegionFile(file)) {
                    return FileVisitResult.CONTINUE;
                }
                if (!Files.exists(sourceDir.resolve(relative))) {
                    Files.deleteIfExists(file);
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                if (exc != null) {
                    throw exc;
                }
                if (!dir.equals(targetDir) && !Files.exists(sourceDir.resolve(targetDir.relativize(dir)))) {
                    try {
                        Files.deleteIfExists(dir);
                    } catch (DirectoryNotEmptyException ignored) {
                        // Directory still contains unmodified region files
                    }
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void deleteTree(Path path) throws IOException {
        if (!Files.exists(path)) {
            return;
        }
        Files.walkFileTree(path, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                if (exc != null) {
                    throw exc;
                }
                Files.deleteIfExists(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    public static boolean hasSnapshot(Path worldDir) {
        return Files.isRegularFile(worldDir.resolve(SNAPSHOT_DIR_NAME).resolve(COMPLETE_MARKER));
    }

    public static void saveSnapshot(MinecraftServer server, Path worldDir) throws IOException {
        PAUSE_JOURNAL.set(true);
        try {
            server.saveEverything(false, true, true);
        } finally {
            PAUSE_JOURNAL.set(false);
        }

        synchronized (JOURNAL_LOCK) {
            Path normalizedWorldDir = worldDir.toAbsolutePath().normalize();
            MortisDiesMod.LOGGER.info("Saving world snapshot for {}", normalizedWorldDir.getFileName());

            Path snapshotDir = normalizedWorldDir.resolve(SNAPSHOT_DIR_NAME);
            Files.createDirectories(snapshotDir);
            Path marker = snapshotDir.resolve(COMPLETE_MARKER);
            Files.deleteIfExists(marker);

            Path baseDir = snapshotDir.resolve(BASE_DIR_NAME);
            Files.createDirectories(baseDir);

            List<Path> worldEntries;
            try (Stream<Path> stream = Files.list(normalizedWorldDir)) {
                worldEntries = stream.toList();
            }

            for (Path entry : worldEntries) {
                String name = entry.getFileName().toString();
                if (EXCLUDED_WORLD_ENTRIES.contains(name)) {
                    continue;
                }
                if (Files.isDirectory(entry)) {
                    copyTree(entry, baseDir.resolve(name), true);
                } else if (!isRegionFile(entry)) {
                    Path dest = baseDir.resolve(name);
                    BasicFileAttributes attrs = Files.readAttributes(entry, BasicFileAttributes.class);
                    if (!isUnchanged(attrs, dest)) {
                        Files.copy(entry, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                    }
                }
            }

            pruneRemoved(normalizedWorldDir, baseDir, Set.of(), true);

            deleteTree(snapshotDir.resolve(COW_DIR_NAME));
            Files.deleteIfExists(snapshotDir.resolve(NEW_REGIONS_FILE));

            Files.writeString(marker, "ok");

            activeWorldDir = normalizedWorldDir;
            BACKED_UP_REGIONS.clear();
            CREATED_REGIONS.clear();
        }
    }

    public static void attachToWorld(Path worldDir) {
        synchronized (JOURNAL_LOCK) {
            Path normalizedWorldDir = worldDir.toAbsolutePath().normalize();
            BACKED_UP_REGIONS.clear();
            CREATED_REGIONS.clear();

            Path snapshotDir = normalizedWorldDir.resolve(SNAPSHOT_DIR_NAME);
            Path marker = snapshotDir.resolve(COMPLETE_MARKER);
            if (!Files.isRegularFile(marker)) {
                activeWorldDir = null;
                return;
            }

            try {
                activeWorldDir = normalizedWorldDir;

                Path cowDir = snapshotDir.resolve(COW_DIR_NAME);
                if (Files.isDirectory(cowDir)) {
                    Files.walkFileTree(cowDir, new SimpleFileVisitor<>() {
                        @Override
                        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                            String rel = cowDir.relativize(file).toString().replace('\\', '/');
                            BACKED_UP_REGIONS.add(rel);
                            return FileVisitResult.CONTINUE;
                        }
                    });
                }

                Path newFile = snapshotDir.resolve(NEW_REGIONS_FILE);
                if (Files.isRegularFile(newFile)) {
                    for (String line : Files.readAllLines(newFile, StandardCharsets.UTF_8)) {
                        String trimmed = line.trim();
                        if (!trimmed.isEmpty()) {
                            CREATED_REGIONS.add(trimmed);
                        }
                    }
                }
            } catch (IOException e) {
                MortisDiesMod.LOGGER.error("Failed to attach CoW snapshot journal", e);
                activeWorldDir = null;
                BACKED_UP_REGIONS.clear();
                CREATED_REGIONS.clear();
            }
        }
    }

    public static void detachFromWorld() {
        synchronized (JOURNAL_LOCK) {
            activeWorldDir = null;
            BACKED_UP_REGIONS.clear();
            CREATED_REGIONS.clear();
        }
    }

    public static void beforeRegionFileOpen(Path regionPath) {
        if (PAUSE_JOURNAL.get() || RewindHandler.isRewinding()) {
            return;
        }
        synchronized (JOURNAL_LOCK) {
            if (activeWorldDir == null) {
                return;
            }
            String rel = toRelativeKey(activeWorldDir, regionPath);
            if (rel == null || BACKED_UP_REGIONS.contains(rel) || CREATED_REGIONS.contains(rel)) {
                return;
            }
            if (!Files.exists(regionPath)) {
                recordNewRegionLocked(rel);
            }
        }
    }

    public static void beforeRegionFileMutate(Path mcaPath, @Nullable Path mccPath) {
        if (PAUSE_JOURNAL.get() || RewindHandler.isRewinding()) {
            return;
        }
        synchronized (JOURNAL_LOCK) {
            if (activeWorldDir == null) {
                return;
            }
            backupRegionIfNeededLocked(mcaPath, true);
            if (mccPath != null && Files.exists(mccPath)) {
                backupRegionIfNeededLocked(mccPath, false);
            }
        }
    }

    public static void beforeExternalChunkCreate(Path mccPath) {
        if (PAUSE_JOURNAL.get() || RewindHandler.isRewinding()) {
            return;
        }
        synchronized (JOURNAL_LOCK) {
            if (activeWorldDir == null) {
                return;
            }
            backupRegionIfNeededLocked(mccPath, true);
        }
    }

    private static void backupRegionIfNeededLocked(Path file, boolean recordNewIfMissing) {
        if (activeWorldDir == null) {
            return;
        }
        String rel = toRelativeKey(activeWorldDir, file);
        if (rel == null || BACKED_UP_REGIONS.contains(rel) || CREATED_REGIONS.contains(rel)) {
            return;
        }
        if (!Files.exists(file)) {
            if (recordNewIfMissing) {
                recordNewRegionLocked(rel);
            }
            return;
        }

        try {
            Path cowDir = activeWorldDir.resolve(SNAPSHOT_DIR_NAME).resolve(COW_DIR_NAME);
            Path dest = cowDir.resolve(rel);
            Path parent = dest.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            Path temp = dest.resolveSibling(dest.getFileName().toString() + ".tmp");
            Files.copy(file, temp, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            try {
                Files.move(temp, dest, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, dest, StandardCopyOption.REPLACE_EXISTING);
            }
            BACKED_UP_REGIONS.add(rel);
        } catch (IOException e) {
            MortisDiesMod.LOGGER.error("Failed to back up region file before write: {}", rel, e);
        }
    }

    private static void recordNewRegionLocked(String rel) {
        if (activeWorldDir == null || !CREATED_REGIONS.add(rel)) {
            return;
        }
        try {
            Path snapshotDir = activeWorldDir.resolve(SNAPSHOT_DIR_NAME);
            Files.createDirectories(snapshotDir);
            Path newFile = snapshotDir.resolve(NEW_REGIONS_FILE);
            Files.writeString(newFile, rel + System.lineSeparator(), StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND, StandardOpenOption.WRITE);
        } catch (IOException e) {
            MortisDiesMod.LOGGER.error("Failed to record new region file: {}", rel, e);
        }
    }

    public static void restoreSnapshot(Path worldDir) throws IOException {
        detachFromWorld();

        Path normalizedWorldDir = worldDir.toAbsolutePath().normalize();
        if (!hasSnapshot(normalizedWorldDir)) {
            throw new IOException("No existing snapshot");
        }

        Path snapshotDir = normalizedWorldDir.resolve(SNAPSHOT_DIR_NAME);
        Path baseDir = snapshotDir.resolve(BASE_DIR_NAME);
        if (Files.isDirectory(baseDir)) {
            copyTree(baseDir, normalizedWorldDir, false);
        }
        pruneRemoved(baseDir, normalizedWorldDir, EXCLUDED_WORLD_ENTRIES, true);

        Path cowDir = snapshotDir.resolve(COW_DIR_NAME);
        if (Files.isDirectory(cowDir)) {
            copyTree(cowDir, normalizedWorldDir, false);
        }

        Path newFile = snapshotDir.resolve(NEW_REGIONS_FILE);
        if (Files.isRegularFile(newFile)) {
            for (String line : Files.readAllLines(newFile, StandardCharsets.UTF_8)) {
                String trimmed = line.trim();
                if (trimmed.isEmpty()) {
                    continue;
                }
                Path target = normalizedWorldDir.resolve(trimmed).normalize();
                if (target.startsWith(normalizedWorldDir) && !target.equals(normalizedWorldDir)) {
                    Files.deleteIfExists(target);
                }
            }
        }

        deleteTree(cowDir);
        Files.deleteIfExists(newFile);
    }
}

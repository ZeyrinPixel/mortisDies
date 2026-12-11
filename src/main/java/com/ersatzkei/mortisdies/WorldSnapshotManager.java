package com.ersatzkei.mortisdies;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

public class WorldSnapshotManager {
    private static final String SNAPSHOT_DIR_NAME = "mortisdies_snapshot";
    private static final String COMPLETE_MARKER = ".complete";
    private static final String SESSION_LOCK = "session.lock";
    private static final Set<String> EXCLUDED_WORLD_ENTRIES = Set.of(SESSION_LOCK, SNAPSHOT_DIR_NAME);

    private static boolean isUnchanged(BasicFileAttributes sourceAttrs, Path target) throws IOException {
        try {
            BasicFileAttributes targetAttrs = Files.readAttributes(target, BasicFileAttributes.class);
            return targetAttrs.isRegularFile()
                    && sourceAttrs.size() == targetAttrs.size()
                    && sourceAttrs.lastModifiedTime().equals(targetAttrs.lastModifiedTime());
        } catch (NoSuchFileException e) {
            return false;
        }
    }

    private static void copyTree(Path source, Path target) throws IOException {
        Files.walkFileTree(source, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) throws IOException {
                Files.createDirectories(target.resolve(source.relativize(dir)));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Path dest = target.resolve(source.relativize(file));
                if (!isUnchanged(attrs, dest)) {
                    Files.copy(file, dest, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static void pruneRemoved(Path sourceDir, Path targetDir, Set<String> skipTopLevel) throws IOException {
        Files.walkFileTree(targetDir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(targetDir)
                        && targetDir.relativize(dir).getNameCount() == 1
                        && skipTopLevel.contains(dir.getFileName().toString())) {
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
                    Files.deleteIfExists(dir);
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    public static boolean hasSnapshot(Path worldDir) {
        return Files.isRegularFile(worldDir.resolve(SNAPSHOT_DIR_NAME).resolve(COMPLETE_MARKER));
    }

    public static void saveSnapshot(Path worldDir) throws IOException {
        MortisDiesMod.LOGGER.info("Saving world snapshot for {}", worldDir.getFileName());
        Path snapshotDir = worldDir.resolve(SNAPSHOT_DIR_NAME);
        Files.createDirectories(snapshotDir);
        Path marker = snapshotDir.resolve(COMPLETE_MARKER);
        Files.deleteIfExists(marker);

        List<Path> entries;
        try (Stream<Path> stream = Files.list(worldDir)) {
            entries = stream.toList();
        }

        for (Path entry : entries) {
            String name = entry.getFileName().toString();
            if (EXCLUDED_WORLD_ENTRIES.contains(name)) {
                continue;
            }
            copyTree(entry, snapshotDir.resolve(name));
        }

        pruneRemoved(worldDir, snapshotDir, Set.of());

        Files.writeString(marker, "ok");
    }

    public static void restoreSnapshot(Path worldDir) throws IOException {
        if (!hasSnapshot(worldDir)) {
            throw new IOException("No existing snapshot");
        }

        Path snapshotDir = worldDir.resolve(SNAPSHOT_DIR_NAME);

        List<Path> entries;
        try (Stream<Path> stream = Files.list(snapshotDir)) {
            entries = stream.toList();
        }

        for (Path entry : entries) {
            String name = entry.getFileName().toString();
            if (name.equals(COMPLETE_MARKER)) {
                continue;
            }
            copyTree(entry, worldDir.resolve(name));
        }

        pruneRemoved(snapshotDir, worldDir, EXCLUDED_WORLD_ENTRIES);
    }
}

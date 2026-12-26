package dev.candycup.lifestealutils.persistence;

import dev.candycup.lifestealutils.gaia.GaiaAuthTokenStore;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;

/**
 * Performs LSU's first-run legacy cleanup.
 */
public final class MigrationController {
    private static final Logger LOGGER = LoggerFactory.getLogger("lifestealutils/persistence/migration");
    private static volatile boolean ranThisSession;

    private MigrationController() {
    }

    /**
     * Runs the legacy-root cleanup once per client session.
     */
    public static void runLegacyCleanupIfNeeded() {
        if (ranThisSession) {
            return;
        }
        ranThisSession = true;

        Path root = PersistentDiskManager.getRootDir();
        TokenMigrationResult tokenMigration = migrateLegacyGaiaTokens(root);
        cleanupLegacyRootArtifacts(root);

        if (tokenMigration.consolidated() > 0 || tokenMigration.deletedLegacy() > 0) {
            LOGGER.info(
                    "legacy cleanup complete: consolidated_tokens={}, deleted_legacy_tokens={}",
                    tokenMigration.consolidated(),
                    tokenMigration.deletedLegacy()
            );
        }
    }

    private static void tryDeleteEmptyDirectory(Path directory) {
        try (var stream = Files.list(directory)) {
            if (stream.findAny().isEmpty()) {
                Files.deleteIfExists(directory);
            }
        } catch (Exception ignored) {
        }
    }

    private static void cleanupLegacyRootArtifacts(Path root) {
        deleteRecursively(root.resolve("alliances"));
        deleteRecursively(root.resolve("gaia"));
        deleteIfExists(root.resolve("knowledge.json"));
        deleteIfExists(root.resolve("player_profile_cache.json"));
    }

    private static void deleteIfExists(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (Exception e) {
            LOGGER.warn("failed to delete legacy path {}", path, e);
        }
    }

    private static void deleteRecursively(Path path) {
        if (!Files.exists(path)) {
            return;
        }
        try {
            Files.walkFileTree(path, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                    Files.deleteIfExists(file);
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path dir, IOException exc) throws IOException {
                    Files.deleteIfExists(dir);
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (Exception e) {
            LOGGER.warn("failed to recursively delete legacy path {}", path, e);
        }
    }

    private static TokenMigrationResult migrateLegacyGaiaTokens(Path root) {
        int deleted = 0;
        int consolidated = 0;
        try (var stream = Files.list(root)) {
            List<Path> roots = stream.filter(Files::isDirectory).toList();
            for (Path userRoot : roots) {
                String folderName = userRoot.getFileName().toString();
                if ("alliances".equals(folderName) || "gaia".equals(folderName)) {
                    continue;
                }
                Path authDir = userRoot.resolve("gaia").resolve("authentication");
                if (!Files.isDirectory(authDir)) {
                    continue;
                }
                Path newTokenPath = authDir.resolve(GaiaAuthTokenStore.TOKEN_FILE_NAME);
                try (var authFiles = Files.list(authDir)) {
                    List<Path> legacyFiles = new ArrayList<>();
                    for (Path file : authFiles.toList()) {
                        String fileName = file.getFileName().toString();
                        if (!fileName.endsWith(GaiaAuthTokenStore.LEGACY_TOKEN_SUFFIX)) {
                            continue;
                        }
                        legacyFiles.add(file);
                    }

                    if (!Files.exists(newTokenPath)) {
                        for (Path legacyFile : legacyFiles) {
                            try {
                                String token = Files.readString(legacyFile).trim();
                                if (token.isBlank()) {
                                    continue;
                                }
                                Files.writeString(newTokenPath, token);
                                consolidated++;
                                break;
                            } catch (Exception ignored) {
                            }
                        }
                    }

                    for (Path legacyFile : legacyFiles) {
                        if (Files.deleteIfExists(legacyFile)) {
                            deleted++;
                        }
                    }
                }
                tryDeleteEmptyDirectory(authDir);
            }
        } catch (Exception e) {
            LOGGER.warn("failed to invalidate legacy Gaia token files", e);
        }
        return new TokenMigrationResult(consolidated, deleted);
    }

    private record TokenMigrationResult(int consolidated, int deletedLegacy) {
    }
}

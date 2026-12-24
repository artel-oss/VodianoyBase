package com.vodianoy.pgvc.config;

import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * One-time, non-destructive migration of the old local configuration files. Before v1.10.8 the files lived in the
 * working directory (plain jar) or next to the jpackage bundle ({@code $APPDIR} layout, i.e. next to the executable on
 * Windows, in the portable root on Linux, and next to the .app on macOS). A file is moved only when its target does not
 * exist yet; an existing target is never overwritten. The source is removed only after the target has been written.
 */
@Slf4j
public final class LegacyConfigMigration {

    public static final String ENVIRONMENTS_FILE = "pgvc-environments.json";
    public static final String SETTINGS_FILE = "pgvc-settings.json";

    private LegacyConfigMigration() {
    }

    public static void migrateIfNeeded(ConfigPaths paths) {
        migrateIfNeeded(paths.environmentsFile(), paths.settingsFile());
    }

    public static void migrateIfNeeded(Path environmentsTarget, Path settingsTarget) {
        migrateIfNeeded(environmentsTarget, settingsTarget, legacyDirectories());
    }

    public static void migrateIfNeeded(Path environmentsTarget, Path settingsTarget, List<Path> legacyDirectories) {
        synchronized (LegacyConfigMigration.class) {
            migrateFile(environmentsTarget, legacyDirectories, ENVIRONMENTS_FILE);
            migrateFile(settingsTarget, legacyDirectories, SETTINGS_FILE);
        }
    }

    /**
     * Legacy directories in priority order: the old jpackage bundle location first (the old portable build used it
     * regardless of the current directory), then the working directory (the old plain-jar default).
     */
    static List<Path> legacyDirectories() {
        Set<Path> directories = new LinkedHashSet<>();
        Path packaged = legacyAppDir(System.getProperty("os.name", ""), System.getProperty("jpackage.app-path"));
        if (packaged != null) {
            directories.add(packaged);
        }
        directories.add(Path.of(System.getProperty("user.dir", ".")).toAbsolutePath().normalize());
        return new ArrayList<>(directories);
    }

    /**
     * Computes the folder that held {@code pgvc-environments.json} in the old jpackage layout. {@code jpackage.app-path}
     * points to the generated launcher; the old build passed {$APPDIR}/../ (Windows), ../.. (Linux) or ../../.. (macOS).
     */
    static Path legacyAppDir(String osName, String jpackageAppPath) {
        if (jpackageAppPath == null || jpackageAppPath.isBlank()) {
            return null;
        }
        Path launcher = Path.of(jpackageAppPath).toAbsolutePath().normalize();
        Path parent = launcher.getParent();
        if (parent == null) {
            return null;
        }
        String os = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            return parent;
        }
        if (os.contains("mac") || os.contains("darwin")) {
            // <root>/VodianoyBase.app/Contents/MacOS/VodianoyBase -> <root>
            Path result = parent;
            for (int i = 0; i < 3; i++) {
                result = result == null ? null : result.getParent();
            }
            return result;
        }
        // <root>/bin/VodianoyBase -> <root>
        return parent.getParent();
    }

    static boolean migrateFile(Path target, List<Path> legacyDirectories, String fileName) {
        Path normalizedTarget = target.toAbsolutePath().normalize();
        if (Files.exists(normalizedTarget)) {
            return false;
        }
        Path source = null;
        for (Path directory : legacyDirectories) {
            if (directory == null) {
                continue;
            }
            Path candidate = directory.toAbsolutePath().normalize().resolve(fileName);
            if (candidate.equals(normalizedTarget)) {
                continue;
            }
            if (Files.isRegularFile(candidate)) {
                source = candidate;
                break;
            }
        }
        if (source == null) {
            return false;
        }
        Path tmp = null;
        try {
            Path parent = normalizedTarget.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            if (Files.exists(normalizedTarget)) {
                return false;
            }
            tmp = Files.createTempFile(parent, fileName + ".", ".migrating");
            Files.copy(source, tmp, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES);
            Files.move(tmp, normalizedTarget);
            tmp = null;
            restrictPermissions(normalizedTarget);
            try {
                Files.delete(source);
            } catch (IOException e) {
                log.warn("Migrated {} to {}, but could not remove the old file: {}", source, normalizedTarget,
                        e.getMessage());
            }
            log.info("Migrated legacy configuration {} -> {}", source, normalizedTarget);
            return true;
        } catch (FileAlreadyExistsException e) {
            log.info("Configuration {} already exists; legacy {} was left untouched", normalizedTarget, source);
            return false;
        } catch (IOException e) {
            log.warn("Cannot migrate legacy configuration {} to {}: {}", source, normalizedTarget, e.getMessage());
            return false;
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // best effort cleanup of the temporary file
                }
            }
        }
    }

    private static void restrictPermissions(Path file) {
        try {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-------"));
        } catch (UnsupportedOperationException | IOException ignored) {
            // Windows and non-POSIX file systems: inherit the destination's ACL/umask
        }
    }
}

package com.vodianoy.pgvc.config;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;

/**
 * Per-user application directories, following the OS conventions:
 * <ul>
 *   <li>Windows: {@code %LOCALAPPDATA%\\Artel\\VodianoyBase\\} (Local, never Roaming: the environment file
 *       contains database passwords);</li>
 *   <li>Linux/other XDG: {@code ${XDG_CONFIG_HOME:-~/.config}/artel/vodianoy-base/} for configuration,
 *       {@code ${XDG_STATE_HOME:-~/.local/state}/artel/vodianoy-base/} for state/logs and
 *       {@code ${XDG_CACHE_HOME:-~/.cache}/artel/vodianoy-base/} for caches;</li>
 *   <li>macOS: {@code ~/Library/Application Support/Artel/VodianoyBase/} for configuration, with the conventional
 *       Logs and Caches directories for state and cache.</li>
 * </ul>
 */
public record AppPaths(Path configDir, Path stateDir, Path cacheDir) {

    public Path environmentsFile() {
        return configDir.resolve("pgvc-environments.json");
    }

    public Path settingsFile() {
        return configDir.resolve("pgvc-settings.json");
    }

    public static AppPaths current() {
        return forEnvironment(System.getProperty("os.name", ""), System.getenv(),
                System.getProperty("user.home", "."));
    }

    /** Pure path resolution, exposed for tests and for environments where system properties are not writable. */
    public static AppPaths forEnvironment(String osName, Map<String, String> environment, String userHome) {
        Path home = Path.of(userHome).toAbsolutePath().normalize();
        String os = osName == null ? "" : osName.toLowerCase(Locale.ROOT);
        if (os.contains("win")) {
            Path localAppData = absoluteEnv(environment, "LOCALAPPDATA", home.resolve("AppData").resolve("Local"));
            Path dir = localAppData.resolve("Artel").resolve("VodianoyBase");
            return new AppPaths(dir, dir, dir);
        }
        if (os.contains("mac") || os.contains("darwin")) {
            Path config = home.resolve("Library").resolve("Application Support").resolve("Artel").resolve("VodianoyBase");
            Path state = home.resolve("Library").resolve("Logs").resolve("Artel").resolve("VodianoyBase");
            Path cache = home.resolve("Library").resolve("Caches").resolve("Artel").resolve("VodianoyBase");
            return new AppPaths(config, state, cache);
        }
        Path configHome = absoluteEnv(environment, "XDG_CONFIG_HOME", home.resolve(".config"));
        Path stateHome = absoluteEnv(environment, "XDG_STATE_HOME", home.resolve(".local").resolve("state"));
        Path cacheHome = absoluteEnv(environment, "XDG_CACHE_HOME", home.resolve(".cache"));
        return new AppPaths(
                configHome.resolve("artel").resolve("vodianoy-base"),
                stateHome.resolve("artel").resolve("vodianoy-base"),
                cacheHome.resolve("artel").resolve("vodianoy-base"));
    }

    private static Path absoluteEnv(Map<String, String> environment, String name, Path fallback) {
        String value = environment.get(name);
        if (value == null || value.isBlank()) {
            return fallback;
        }
        Path path = Path.of(value);
        return path.isAbsolute() ? path.normalize() : fallback;
    }
}

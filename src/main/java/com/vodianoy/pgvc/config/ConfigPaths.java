package com.vodianoy.pgvc.config;

import java.nio.file.Path;

/**
 * Resolves the two local JSON configuration files. A blank {@code pgvc.environments-file} selects the per-user
 * configuration directory for the current OS; an explicit value keeps the old custom/portable behavior. A blank
 * {@code pgvc.settings-file} means {@code pgvc-settings.json} next to the resolved environments file.
 */
public record ConfigPaths(Path environmentsFile, Path settingsFile) {

    public static ConfigPaths resolve(PgVcProperties properties) {
        return resolve(properties, AppPaths.current());
    }

    static ConfigPaths resolve(PgVcProperties properties, AppPaths directories) {
        String configuredEnvironments = properties.getEnvironmentsFile();
        Path environments = isBlank(configuredEnvironments)
                ? directories.environmentsFile().toAbsolutePath().normalize()
                : Path.of(configuredEnvironments).toAbsolutePath().normalize();
        String configuredSettings = properties.getSettingsFile();
        Path settings = isBlank(configuredSettings)
                ? environments.resolveSibling("pgvc-settings.json")
                : Path.of(configuredSettings).toAbsolutePath().normalize();
        return new ConfigPaths(environments, settings);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}

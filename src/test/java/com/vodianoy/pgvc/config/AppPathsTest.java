package com.vodianoy.pgvc.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AppPathsTest {

    @TempDir
    Path temp;

    @Test
    void windowsUsesLocalAppDataNotRoaming() {
        Path local = temp.resolve("LocalAppData");
        Path roaming = temp.resolve("Roaming");
        AppPaths paths = AppPaths.forEnvironment("Windows 11",
                Map.of("LOCALAPPDATA", local.toString(), "APPDATA", roaming.toString()), temp.resolve("home").toString());

        Path expected = local.resolve("Artel").resolve("VodianoyBase").toAbsolutePath().normalize();
        assertThat(paths.configDir()).isEqualTo(expected);
        assertThat(paths.stateDir()).isEqualTo(expected);
        assertThat(paths.cacheDir()).isEqualTo(expected);
        assertThat(paths.configDir().startsWith(roaming)).isFalse();
    }

    @Test
    void linuxUsesXdgConfigStateAndCacheHome() {
        Path configHome = temp.resolve("xdg-config");
        Path stateHome = temp.resolve("xdg-state");
        Path cacheHome = temp.resolve("xdg-cache");
        AppPaths paths = AppPaths.forEnvironment("Linux",
                Map.of("XDG_CONFIG_HOME", configHome.toString(), "XDG_STATE_HOME", stateHome.toString(),
                        "XDG_CACHE_HOME", cacheHome.toString()), temp.resolve("home").toString());

        assertThat(paths.configDir()).isEqualTo(configHome.resolve("artel").resolve("vodianoy-base").toAbsolutePath().normalize());
        assertThat(paths.stateDir()).isEqualTo(stateHome.resolve("artel").resolve("vodianoy-base").toAbsolutePath().normalize());
        assertThat(paths.cacheDir()).isEqualTo(cacheHome.resolve("artel").resolve("vodianoy-base").toAbsolutePath().normalize());
    }

    @Test
    void linuxFallsBackToXdgDefaultsAndIgnoresRelativeXdgValues() {
        Path home = temp.resolve("home");
        AppPaths defaults = AppPaths.forEnvironment("Linux", Map.of(), home.toString());
        assertThat(defaults.configDir()).isEqualTo(home.resolve(".config").resolve("artel").resolve("vodianoy-base").toAbsolutePath().normalize());
        assertThat(defaults.stateDir()).isEqualTo(home.resolve(".local").resolve("state").resolve("artel").resolve("vodianoy-base").toAbsolutePath().normalize());
        assertThat(defaults.cacheDir()).isEqualTo(home.resolve(".cache").resolve("artel").resolve("vodianoy-base").toAbsolutePath().normalize());

        AppPaths relative = AppPaths.forEnvironment("Linux",
                Map.of("XDG_CONFIG_HOME", "relative-config", "XDG_STATE_HOME", "relative-state", "XDG_CACHE_HOME", "relative-cache"),
                home.toString());
        assertThat(relative).isEqualTo(defaults);
    }

    @Test
    void macosUsesApplicationSupportAndConventionalLogsAndCaches() {
        Path home = temp.resolve("home");
        AppPaths paths = AppPaths.forEnvironment("Mac OS X", Map.of(), home.toString());
        assertThat(paths.configDir()).isEqualTo(home.resolve("Library").resolve("Application Support").resolve("Artel").resolve("VodianoyBase").toAbsolutePath().normalize());
        assertThat(paths.stateDir()).isEqualTo(home.resolve("Library").resolve("Logs").resolve("Artel").resolve("VodianoyBase").toAbsolutePath().normalize());
        assertThat(paths.cacheDir()).isEqualTo(home.resolve("Library").resolve("Caches").resolve("Artel").resolve("VodianoyBase").toAbsolutePath().normalize());
    }

    @Test
    void blankPropertiesUseTheOsConfigDirectoryAndSiblingSettings() {
        AppPaths dirs = new AppPaths(temp.resolve("config"), temp.resolve("state"), temp.resolve("cache"));
        ConfigPaths paths = ConfigPaths.resolve(new PgVcProperties(), dirs);

        assertThat(paths.environmentsFile()).isEqualTo(dirs.environmentsFile().toAbsolutePath().normalize());
        assertThat(paths.settingsFile()).isEqualTo(dirs.settingsFile().toAbsolutePath().normalize());
    }

    @Test
    void explicitEnvironmentsFileKeepsCustomPortablePathAndSettingsStayNextToIt() {
        Path custom = temp.resolve("custom-portable").resolve("env.json");
        PgVcProperties properties = new PgVcProperties();
        properties.setEnvironmentsFile(custom.toString());
        ConfigPaths paths = ConfigPaths.resolve(properties, new AppPaths(temp.resolve("cfg"), temp.resolve("state"), temp.resolve("cache")));

        assertThat(paths.environmentsFile()).isEqualTo(custom.toAbsolutePath().normalize());
        assertThat(paths.settingsFile()).isEqualTo(custom.resolveSibling("pgvc-settings.json").toAbsolutePath().normalize());
    }
}

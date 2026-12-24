package com.vodianoy.pgvc.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LegacyConfigMigrationTest {

    @TempDir
    Path temp;

    @Test
    void movesBothOldFilesFromCwdWhenTargetsDoNotExist() throws IOException {
        Path targetDir = temp.resolve("new-config");
        Path cwd = temp.resolve("cwd");
        Files.createDirectories(cwd);
        Files.writeString(cwd.resolve(LegacyConfigMigration.ENVIRONMENTS_FILE), "{\"source\":\"cwd\"}");
        Files.writeString(cwd.resolve(LegacyConfigMigration.SETTINGS_FILE), "{\"source\":\"cwd-settings\"}");

        Path environments = targetDir.resolve(LegacyConfigMigration.ENVIRONMENTS_FILE);
        Path settings = targetDir.resolve(LegacyConfigMigration.SETTINGS_FILE);
        LegacyConfigMigration.migrateIfNeeded(environments, settings, List.of(cwd));

        assertThat(Files.readString(environments)).isEqualTo("{\"source\":\"cwd\"}");
        assertThat(Files.readString(settings)).isEqualTo("{\"source\":\"cwd-settings\"}");
        assertThat(cwd.resolve(LegacyConfigMigration.ENVIRONMENTS_FILE)).doesNotExist();
        assertThat(cwd.resolve(LegacyConfigMigration.SETTINGS_FILE)).doesNotExist();

        // A second start is a no-op: the target exists and no legacy source is left.
        Files.writeString(cwd.resolve(LegacyConfigMigration.ENVIRONMENTS_FILE), "{\"source\":\"late\"}");
        LegacyConfigMigration.migrateIfNeeded(environments, settings, List.of(cwd));
        assertThat(Files.readString(environments)).isEqualTo("{\"source\":\"cwd\"}");
        assertThat(cwd.resolve(LegacyConfigMigration.ENVIRONMENTS_FILE)).exists();
    }

    @Test
    void neverOverwritesAnExistingTargetButStillMigratesTheOtherFile() throws IOException {
        Path targetDir = temp.resolve("new-config");
        Path cwd = temp.resolve("cwd");
        Files.createDirectories(targetDir);
        Files.createDirectories(cwd);
        Path environments = targetDir.resolve(LegacyConfigMigration.ENVIRONMENTS_FILE);
        Path settings = targetDir.resolve(LegacyConfigMigration.SETTINGS_FILE);
        Files.writeString(environments, "{\"source\":\"new\"}");
        Files.writeString(cwd.resolve(LegacyConfigMigration.ENVIRONMENTS_FILE), "{\"source\":\"old\"}");
        Files.writeString(cwd.resolve(LegacyConfigMigration.SETTINGS_FILE), "{\"source\":\"old-settings\"}");

        LegacyConfigMigration.migrateIfNeeded(environments, settings, List.of(cwd));

        assertThat(Files.readString(environments)).isEqualTo("{\"source\":\"new\"}");
        assertThat(cwd.resolve(LegacyConfigMigration.ENVIRONMENTS_FILE)).exists();
        assertThat(Files.readString(settings)).isEqualTo("{\"source\":\"old-settings\"}");
        assertThat(cwd.resolve(LegacyConfigMigration.SETTINGS_FILE)).doesNotExist();
    }

    @Test
    void prefersTheOldPackagedLocationOverTheWorkingDirectory() throws IOException {
        Path packaged = temp.resolve("portable-root");
        Path cwd = temp.resolve("cwd");
        Path targetDir = temp.resolve("new-config");
        Files.createDirectories(packaged);
        Files.createDirectories(cwd);
        Files.writeString(packaged.resolve(LegacyConfigMigration.ENVIRONMENTS_FILE), "{\"source\":\"packaged\"}");
        Files.writeString(cwd.resolve(LegacyConfigMigration.ENVIRONMENTS_FILE), "{\"source\":\"cwd\"}");

        Path environments = targetDir.resolve(LegacyConfigMigration.ENVIRONMENTS_FILE);
        Path settings = targetDir.resolve(LegacyConfigMigration.SETTINGS_FILE);
        LegacyConfigMigration.migrateIfNeeded(environments, settings, List.of(packaged, cwd));

        assertThat(Files.readString(environments)).isEqualTo("{\"source\":\"packaged\"}");
        assertThat(packaged.resolve(LegacyConfigMigration.ENVIRONMENTS_FILE)).doesNotExist();
        assertThat(cwd.resolve(LegacyConfigMigration.ENVIRONMENTS_FILE)).exists();
    }

    @Test
    void mapsTheOldJpackageConfigLocationForEachPlatform() {
        Path root = temp.resolve("portable-root").toAbsolutePath().normalize();

        Path windowsLauncher = root.resolve("VodianoyBase.exe");
        assertThat(LegacyConfigMigration.legacyAppDir("Windows 11", windowsLauncher.toString())).isEqualTo(root);

        Path linuxLauncher = root.resolve("bin").resolve("VodianoyBase");
        assertThat(LegacyConfigMigration.legacyAppDir("Linux", linuxLauncher.toString())).isEqualTo(root);

        Path macLauncher = root.resolve("VodianoyBase.app").resolve("Contents").resolve("MacOS").resolve("VodianoyBase");
        assertThat(LegacyConfigMigration.legacyAppDir("Mac OS X", macLauncher.toString())).isEqualTo(root);

        assertThat(LegacyConfigMigration.legacyAppDir("Linux", null)).isNull();
        assertThat(LegacyConfigMigration.legacyAppDir("Linux", " ")).isNull();
    }
}

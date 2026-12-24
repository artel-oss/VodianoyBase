package com.vodianoy.pgvc.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Application settings ({@code pgvc.*} in application.yml or command line). */
@Data
@ConfigurationProperties(prefix = "pgvc")
public class PgVcProperties {

    /**
     * JSON file with the environment list. Blank (the default) uses the per-user OS configuration directory resolved by
     * {@link AppPaths}; an explicit value keeps the old custom/portable behavior and is resolved as given.
     */
    private String environmentsFile = "";

    /**
     * JSON file with the installation settings (default ignore rules of comparisons). Blank: {@code pgvc-settings.json}
     * next to the resolved environments file (including an explicitly configured environments file).
     */
    private String settingsFile = "";

    /** Timeout for opening a connection to an environment, in seconds. */
    private int connectTimeoutSeconds = 5;

    /** Maximum number of pooled connections per environment. */
    private int maxPoolSize = 4;

    /** Default {@code lock_timeout} of migrations, rollbacks and pushes (a request can override it). */
    private String lockTimeout = "3s";

    /** Default {@code statement_timeout} of migrations, rollbacks and pushes (a request can override it). */
    private String statementTimeout = "60s";

    /**
     * Open the UI URL in the default desktop browser after the embedded server is ready. Disable on servers without
     * a desktop or when a reverse proxy should be opened instead: {@code --pgvc.open-browser=false}.
     */
    private boolean openBrowser = true;
}

package com.vodianoy.pgvc.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.web.context.WebServerApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.net.URI;
import java.util.Locale;

/**
 * Opens the UI in the default browser when the embedded server is ready. The URL uses the real port of the web server,
 * so {@code --server.port=9000} opens {@code http://localhost:9000/}. Headless servers and CLI runs are skipped; the
 * URL is always logged so it can still be opened manually. Disable auto-opening with {@code --pgvc.open-browser=false}.
 */
@Slf4j
@Component
public class BrowserLauncher {

    private final PgVcProperties properties;
    private final Environment environment;

    public BrowserLauncher(PgVcProperties properties, Environment environment) {
        this.properties = properties;
        this.environment = environment;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady(ApplicationReadyEvent event) {
        if (!(event.getApplicationContext() instanceof WebServerApplicationContext web)) {
            return; // CLI mode or a test without a real web server
        }
        int port = web.getWebServer().getPort();
        if (port <= 0) {
            return;
        }
        String url = browserUrl(environment.getProperty("server.address", "127.0.0.1"), port);
        log.info("Artel VodianoyBase UI: {}", url);
        if (!properties.isOpenBrowser()) {
            return;
        }
        try {
            if (GraphicsEnvironment.isHeadless()) {
                log.info("Headless environment: open {} in a browser manually", url);
                return;
            }
            if (Desktop.isDesktopSupported()) {
                Desktop desktop = Desktop.getDesktop();
                if (desktop.isSupported(Desktop.Action.BROWSE)) {
                    desktop.browse(URI.create(url));
                    log.info("Opened {} in the default browser", url);
                    return;
                }
            }
        } catch (Throwable e) {
            // A missing desktop session or AWT problems must never stop the server; try the OS opener below.
            log.debug("Desktop.browse failed for {}: {}", url, e.toString());
        }
        if (openWithOsCommand(url)) {
            log.info("Opened {} with the OS default browser", url);
        } else {
            log.info("Could not open {} automatically: open it in a browser manually", url);
        }
    }

    /** Fallback for runtimes without Desktop/AWT support: hand the URL to the OS default opener. */
    private boolean openWithOsCommand(String url) {
        try {
            String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
            ProcessBuilder builder;
            if (os.contains("win")) {
                builder = new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", url);
            } else if (os.contains("mac")) {
                builder = new ProcessBuilder("open", url);
            } else {
                builder = new ProcessBuilder("xdg-open", url);
            }
            builder.redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD);
            builder.start();
            return true;
        } catch (Exception e) {
            log.debug("OS browser opener failed for {}: {}", url, e.toString());
            return false;
        }
    }

    /** URL to open for the given server address and actual port. Wildcard/loopback addresses map to localhost. */
    static String browserUrl(String serverAddress, int port) {
        String host = serverAddress == null ? "" : serverAddress.trim();
        boolean local = host.isEmpty() || "0.0.0.0".equals(host) || "::".equals(host) || "[::]".equals(host)
                || "127.0.0.1".equals(host) || "localhost".equalsIgnoreCase(host);
        if (local) {
            host = "localhost";
        } else if (host.contains(":") && !host.startsWith("[")) {
            host = "[" + host + "]";
        }
        return "http://" + host + ":" + port + "/";
    }
}

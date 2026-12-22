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
        log.info("VodianoyBase UI: {}", url);
        if (!properties.isOpenBrowser()) {
            return;
        }
        if (GraphicsEnvironment.isHeadless()) {
            log.info("Headless environment: open {} in a browser manually", url);
            return;
        }
        try {
            if (!Desktop.isDesktopSupported()) {
                log.info("Desktop browser is not supported: open {} manually", url);
                return;
            }
            Desktop desktop = Desktop.getDesktop();
            if (!desktop.isSupported(Desktop.Action.BROWSE)) {
                log.info("Browsing from the desktop is not supported: open {} manually", url);
                return;
            }
            desktop.browse(URI.create(url));
            log.info("Opened {} in the default browser", url);
        } catch (Exception e) {
            // A missing desktop session must never stop the server.
            log.warn("Could not open {} in the default browser ({}): open it manually", url, e.toString());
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

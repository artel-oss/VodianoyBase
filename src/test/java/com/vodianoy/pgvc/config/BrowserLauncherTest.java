package com.vodianoy.pgvc.config;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BrowserLauncherTest {

    @Test
    void buildsUrlFromServerAddressAndActualPort() {
        assertThat(BrowserLauncher.browserUrl("127.0.0.1", 8765)).isEqualTo("http://localhost:8765/");
        assertThat(BrowserLauncher.browserUrl("0.0.0.0", 9000)).isEqualTo("http://localhost:9000/");
        assertThat(BrowserLauncher.browserUrl("::", 9001)).isEqualTo("http://localhost:9001/");
        assertThat(BrowserLauncher.browserUrl("192.168.1.10", 8765)).isEqualTo("http://192.168.1.10:8765/");
        assertThat(BrowserLauncher.browserUrl("::1", 8765)).isEqualTo("http://[::1]:8765/");
    }
}

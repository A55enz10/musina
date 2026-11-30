package it.musina.web;

import static org.assertj.core.api.Assertions.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class LocalBrowserLauncherTest {
    @Test
    void browserIsOptInAndUsesBoundPortOnlyAfterReadinessOnce() {
        var environment = new MockEnvironment();
        var calls = new ArrayList<List<String>>();
        var launcher = new LocalBrowserLauncher(environment) {
            @Override
            void launch(List<String> command) {
                calls.add(command);
            }
        };
        launcher.ready();
        assertThat(calls).isEmpty();
        environment.withProperty("musina.open-browser", "true");
        launcher.ready();
        assertThat(calls).isEmpty();
        environment.withProperty("local.server.port", "18083");
        launcher.ready();
        launcher.ready();
        assertThat(calls).hasSize(1);
        assertThat(String.join(" ", calls.getFirst())).contains("http://127.0.0.1:18083");
    }

    @Test
    void browserFailureDoesNotStopApplication() {
        var launcher =
                new LocalBrowserLauncher(new MockEnvironment()
                        .withProperty("musina.open-browser", "true")
                        .withProperty("local.server.port", "8080")) {
                    @Override
                    void launch(List<String> command) throws IOException {
                        throw new IOException("synthetic failure");
                    }
                };
        assertThatCode(launcher::ready).doesNotThrowAnyException();
    }

    @Test
    void commandsAreLocalAndWindowsWindowIsHidden() {
        assertThat(LocalBrowserLauncher.command("Windows 11", 8080)).containsSubsequence("-WindowStyle", "Hidden");
        assertThat(LocalBrowserLauncher.command("Mac OS X", 8080)).containsExactly("open", "http://127.0.0.1:8080");
        assertThat(LocalBrowserLauncher.command("Darwin", 8080)).containsExactly("open", "http://127.0.0.1:8080");
        assertThat(LocalBrowserLauncher.command("Linux", 8080)).containsExactly("xdg-open", "http://127.0.0.1:8080");
        assertThatIllegalArgumentException().isThrownBy(() -> LocalBrowserLauncher.command("Windows", 0));
    }
}

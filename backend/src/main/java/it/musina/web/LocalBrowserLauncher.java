package it.musina.web;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** Apertura locale opzionale: il server resta un normale processo Java, senza supervisori. */
@Component
public class LocalBrowserLauncher {
    private static final Logger log = LoggerFactory.getLogger(LocalBrowserLauncher.class);
    private final Environment environment;
    private boolean opened;

    public LocalBrowserLauncher(Environment environment) {
        this.environment = environment;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void ready() {
        if (opened || !environment.getProperty("musina.open-browser", Boolean.class, false)) return;
        Integer port = environment.getProperty("local.server.port", Integer.class);
        if (port == null || port < 1 || port > 65535) return;
        opened = true;
        String url = "http://127.0.0.1:" + port;
        log.info("Musina pronta: {}", url);
        try {
            launch(command(System.getProperty("os.name"), port));
        } catch (IOException ex) {
            log.warn("Apertura automatica non disponibile. Apri il browser su {}", url);
        }
    }

    static List<String> command(String os, int port) {
        if (port < 1 || port > 65535) throw new IllegalArgumentException("Porta non valida");
        String url = "http://127.0.0.1:" + port;
        String platform = os.toLowerCase(Locale.ROOT);
        if (platform.startsWith("windows"))
            return List.of(
                    "powershell.exe",
                    "-NoProfile",
                    "-NonInteractive",
                    "-WindowStyle",
                    "Hidden",
                    "-Command",
                    "Start-Process -FilePath '" + url + "'");
        return List.of(platform.contains("mac") || platform.contains("darwin") ? "open" : "xdg-open", url);
    }

    void launch(List<String> command) throws IOException {
        new ProcessBuilder(command)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start();
    }
}

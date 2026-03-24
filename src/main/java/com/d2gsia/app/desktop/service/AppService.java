package com.d2gsia.app.desktop.service;

import com.d2gsia.app.analyzer.config.GSIServerManager;
import com.d2gsia.app.desktop.model.AppSettings;
import com.d2gsia.app.desktop.model.ImageProcessingSettings;
import javafx.application.Platform;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Service
@RequiredArgsConstructor
public class AppService {

    @Getter
    private volatile boolean running = false;
    private final AtomicBoolean transitioning = new AtomicBoolean(false); // true while stop or start is in progress — UI should disable Enable/Save/Disable

    @Setter
    private Runnable stateListener; // FX-thread callback fired whenever running or transitioning changes

    private final SettingsService settingsService;
    private final LanguageService languageService;
    private final PortCheckService portCheckService;
    private final GSIServerManager gsiServerManager;

    public boolean isTransitioning() {
        return transitioning.get();
    }

    /**
     * Synchronous enable. Called only from a background thread.
     * Returns empty on success, or an error message string.
     */
    public Optional<String> enable() {
        if (running) {
            return Optional.empty();
        }

        List<String> missing = collectMissingFields();
        if (!missing.isEmpty()) {
            log.warn("Cannot enable — missing: {}", missing);
            return Optional.of(buildMissingMessage(missing));
        }

        // Validate GSI port range and availability
        AppSettings appSetting = settingsService.loadSettings();
        String port = appSetting.getGsiPort();

        Optional<String> portError = portCheckService.validatePort(port);
        if (portError.isPresent()) {
            String msg = languageService.get(portError.get());
            log.warn("Cannot enable — port check failed: {}", portError.get());
            return Optional.of(msg);
        }

        running = true;
        settingsService.updateEnabledState(true);
        log.info("AppService enabled");
        executeMainFunction(new ImageProcessingSettings(port, appSetting.getOllamaApiKey(), appSetting.getSelectedModel(), appSetting.getExternalServerUrl(), appSetting.isScreenshotSaveEnabled()));
        return Optional.empty();
    }

    /**
     * Non-blocking disable with an optional completion callback.
     * <p>
     * Sets {@code running=false} immediately, fires state notification,
     * then runs {@link #stopMainFunction()} on a background thread.
     * While stopping, {@code transitioning=true} — UI blocks Enable/Save.
     * When stop completes: {@code transitioning=false}, state notification fires,
     * then {@code onDisabled} is invoked (if non-null) — already on the FX thread.
     *
     * @param onDisabled called on the FX thread after stop completes, or null
     */
    public void disable(Runnable onDisabled) {
        if (running) {
            running = false;
            settingsService.updateEnabledState(false);
            log.info("AppService disabling — stopping main function async");

            transitioning.set(true);
            notifyState(); // → UI disables controls immediately

            CompletableFuture.runAsync(this::stopMainFunction)
                    .exceptionally(ex -> {
                        log.error("Error stopping main function: {}", ex.getMessage(), ex);
                        return null;
                    })
                    .thenRun(() -> {
                        transitioning.set(false);
                        log.info("AppService stop complete");
                        notifyState(); // → UI re-enables controls
                        if (onDisabled != null) Platform.runLater(onDisabled);
                    });
        }
    }

    /**
     * Async save-animation flow:
     * <ol>
     *   <li>Sets {@code transitioning=true} → UI disables Enable/Disable/Save</li>
     *   <li>If running: stops main function on background thread</li>
     *   <li>After stop: enables and starts main function</li>
     *   <li>Sets {@code transitioning=false} → UI re-enables controls</li>
     *   <li>Calls {@code onEnabled} on FX thread</li>
     * </ol>
     * The FX thread is never blocked.
     */
    public void reEnableAsync(Runnable onEnabled) {
        log.info("Re-enabling async for Save animation");

        transitioning.set(true);
        notifyState(); // → UI disables controls

        CompletableFuture<Void> stopFuture;
        if (running) {
            running = false;
            settingsService.updateEnabledState(false);
            log.info("AppService disabling before re-enable");
            stopFuture = CompletableFuture.runAsync(this::stopMainFunction)
                    .exceptionally(ex -> {
                        log.error("Stop error during re-enable: {}", ex.getMessage(), ex);
                        return null;
                    });
        } else {
            stopFuture = CompletableFuture.completedFuture(null);
        }

        stopFuture.thenRunAsync(() -> {
                    enable().ifPresent(s -> log.warn("Re-enable failed: {}", s));
                })
                .thenRun(() -> {
                    transitioning.set(false);
                    log.info("AppService re-enable complete");
                    Platform.runLater(() -> { // onEnabled already runs on FX thread; notifyState included via callback
                        notifyState(); // → UI re-enables controls
                        onEnabled.run();
                    });
                });
    }

    // ─── Startup ──────────────────────────────────────────────────────

    public void initializeFromSettings() {
        AppSettings appSettings = settingsService.loadSettings();
        if (appSettings.isAutoStart()) {
            log.info("autoStart=true — enabling on startup");
            enable().ifPresent(err -> log.warn("Auto-start blocked: {}", err));
        } else {
            log.info("autoStart=false — starting inactive");
        }
    }

    // ─── Validation ───────────────────────────────────────────────────

    private List<String> collectMissingFields() {
        AppSettings appSettings = settingsService.loadSettings();
        List<String> missing = new ArrayList<>();
        if (appSettings.getOllamaApiKey().isBlank()) missing.add("field.apiKey.label");
        if (appSettings.getSelectedModel().isBlank()) missing.add("field.model.label");
        if (appSettings.getGsiPort().isBlank()) missing.add("field.port.label");
        if (appSettings.getExternalServerUrl().isBlank()) missing.add("field.url.label");
        if (appSettings.getDota2Path().isBlank()) missing.add("field.dota2Path.label");
        return missing;
    }

    private String buildMissingMessage(List<String> fieldKeys) {
        StringBuilder sb = new StringBuilder(languageService.get("notify.enableBlocked")).append("\n");
        for (String key : fieldKeys) {
            sb.append("  • ").append(languageService.get(key)).append("\n");
        }
        return sb.toString().trim();
    }

    private void notifyState() {
        Runnable listener = stateListener;
        if (listener != null) {
            Platform.runLater(listener);
        }
    }

    // ─── Implementation hooks — override / replace in production ──────

    private void executeMainFunction(ImageProcessingSettings settings) {
        gsiServerManager.startGsiServer(settings);
        log.info("[GSI] Main function started");
    }

    private void stopMainFunction() {
        gsiServerManager.stopGsiServer();
        log.info("[GSI] Main function stopped");
    }
}
package com.d2gsia.app.analyzer.config;

import com.d2gsia.app.analyzer.listener.PlayingGameStateListener;
import com.d2gsia.app.desktop.model.ImageProcessingSettings;
import com.github.mrbean355.dota2.server.GameStateServer;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class GSIServerManager {

    private final PlayingGameStateListener playingListener;
    private GameStateServer gsiServer;

    public void startGsiServer(ImageProcessingSettings settings) {
        log.info("Running Dota 2 GSI server on {} port...", settings.getPort());

        gsiServer = GameStateServer.create(settings.getPort())
                .setPlayingListener(gameState ->
                        playingListener.onGameStateUpdate(  // Information is only available for the CURRENT player.
                                gameState,
                                settings.getOllamaApiKey(),
                                settings.getSelectedModel(),
                                settings.getBaseUrl(),
                                settings.isScreenshotSaveEnabled()
                        )
                )
                .setErrorHandler((throwable, json) -> log.warn("[GSIServerManager]: {}", throwable));
        gsiServer.startAsync();

        log.info("Dota 2 GSI server launched on {} port", settings.getPort());
    }

    @PreDestroy
    public synchronized void stopGsiServer() {
        if (gsiServer != null) {
            log.info("Stopping GSI server...");
            gsiServer.stop(5_000L, 5_000L); // stop() takes a timeout in milliseconds to wait for completion
            gsiServer = null;
        }
    }
}

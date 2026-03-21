package com.d2gsia.app;

import com.d2gsia.app.desktop.service.AppService;
import com.d2gsia.app.desktop.service.GsiConfigService;
import com.d2gsia.app.desktop.service.IconService;
import com.d2gsia.app.desktop.service.LanguageService;
import com.d2gsia.app.desktop.service.OllamaModelRetrievalService;
import com.d2gsia.app.desktop.service.PortCheckService;
import com.d2gsia.app.desktop.service.SettingsService;
import com.d2gsia.app.desktop.service.SteamLaunchService;
import com.d2gsia.app.desktop.ui.AboutWindow;
import com.d2gsia.app.desktop.ui.InstructionWindow;
import com.d2gsia.app.desktop.ui.MainWindow;
import com.d2gsia.app.desktop.ui.ToastNotification;
import com.d2gsia.app.desktop.ui.TrayManager;
import com.fasterxml.jackson.databind.ObjectMapper;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.stage.Stage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;

import javax.swing.*;
import java.util.concurrent.CompletableFuture;

@Slf4j
@EnableFeignClients
@SpringBootApplication
public class D2GSIAApplication extends Application {

    private static ConfigurableApplicationContext springContext;

    public static void main(String[] args) {
        log.info("Starting D2GSIA");

        springContext = SpringApplication.run(D2GSIAApplication.class, args);
        Application.launch(D2GSIAApplication.class, args);
    }

    @Override
    public void init() {
        Platform.setImplicitExit(false);
        System.setProperty("java.awt.headless", "false"); // Robot required
    }

    @Override
    public void start(Stage primaryStage) {
        log.info("JavaFX start");

        OllamaModelRetrievalService ollamaModelRetrievalService = springContext.getBean(OllamaModelRetrievalService.class);
        SteamLaunchService steamLaunchService = springContext.getBean(SteamLaunchService.class);
        GsiConfigService gsiConfigService = springContext.getBean(GsiConfigService.class);
        PortCheckService portCheckService = springContext.getBean(PortCheckService.class);
        SettingsService settingsService = springContext.getBean(SettingsService.class);
        LanguageService languageService = springContext.getBean(LanguageService.class);
        IconService iconService = springContext.getBean(IconService.class);
        AppService appService = springContext.getBean(AppService.class);

        // Init toast UTILITY owner before any window creation
        ToastNotification.initOwner();
        languageService.loadFromSettings();

        AboutWindow aboutWindow = new AboutWindow(languageService);
        InstructionWindow instructionWindow = new InstructionWindow(languageService);
        MainWindow mainWindow = new MainWindow(ollamaModelRetrievalService, gsiConfigService, settingsService, appService, languageService);
        TrayManager trayManager = new TrayManager(appService, mainWindow, aboutWindow, instructionWindow, iconService, languageService);

        mainWindow.setSteamLaunchService(steamLaunchService);
        mainWindow.setInstructionWindow(instructionWindow);
        mainWindow.setPortCheckService(portCheckService);
        mainWindow.setIconService(iconService);
        mainWindow.setTrayManager(trayManager);

        SwingUtilities.invokeLater(() -> {
            trayManager.initialize();
            log.info("Tray initialized");
        });

        languageService.langProperty().addListener(
                (obs, oldLang, newLang) -> trayManager.updateMenuLabels()
        );

        // ─── Startup: fetch models, validate saved model ──────────────
        String savedModel = settingsService.loadSettings().getSelectedModel();
        CompletableFuture.supplyAsync(ollamaModelRetrievalService::fetchWithResult)
                .thenAccept(result -> {
                    if (!result.isSuccess()) {
                        log.warn("Startup model fetch failed");
                        SwingUtilities.invokeLater(() -> trayManager.showTrayWarning(languageService.get("notify.fetchError")));
                        return;
                    }
                    if (!savedModel.isBlank() && !result.models().contains(savedModel)) {
                        log.warn("Saved model '{}' no longer available — resetting", savedModel);
                        settingsService.resetModel();
                        SwingUtilities.invokeLater(() -> trayManager.showTrayWarning(languageService.get("notify.modelGone")));
                        Platform.runLater(() -> mainWindow.setStartupWarning(languageService.get("notify.modelGone")));
                    }
                });

        appService.initializeFromSettings();
        log.info("D2GSIA running — system tray");

        // ─── Startup toast ────────────────────────────────────────
        // Small delay so the tray icon and FX popup owner are ready
        Platform.runLater(() -> {
            if (appService.isRunning()) {
                trayManager.showTrayBalloon(languageService.get("notify.startup.enabled"));
            } else {
                trayManager.showTrayBalloon(languageService.get("notify.startup.idle"));
            }
        });
    }

    @Override
    public void stop() {
        log.info("JavaFX stop");
        if (springContext != null) {
            springContext.close();
        }
    }

    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper();
    }
}

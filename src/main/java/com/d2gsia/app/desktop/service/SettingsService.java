package com.d2gsia.app.desktop.service;

import com.d2gsia.app.desktop.model.AppSettings;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.logging.log4j.util.Strings;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Slf4j
@Service
@RequiredArgsConstructor
public class SettingsService {

    private static final String SETTINGS_DIR = System.getProperty("user.home") + File.separator + ".d2gsia";
    private static final String SETTINGS_FILE = SETTINGS_DIR + File.separator + "settings.json";

    private final ApiKeyEncryption encryption;
    private final ObjectMapper objectMapper;
    private AppSettings cachedSettings;

    public AppSettings loadSettings() {
        return cachedSettings != null ? cachedSettings : loadFromDisk();
    }

    private AppSettings loadFromDisk() {
        File settingsFile = new File(SETTINGS_FILE);
        if (!settingsFile.exists()) {
            log.info("No settings file found at {}, returning defaults", SETTINGS_FILE);
            cachedSettings = new AppSettings();
            return cachedSettings;
        }

        try {
            cachedSettings = objectMapper.readValue(settingsFile, AppSettings.class);
            String decrypted = encryption.decrypt(cachedSettings.getOllamaApiKey()); // Decrypt API key — transparently handles legacy plaintext values
            cachedSettings.setOllamaApiKey(decrypted);
            log.info("Settings loaded from {}", SETTINGS_FILE);
        } catch (IOException e) {
            log.error("Failed to load settings from {}: {}", SETTINGS_FILE, e.getMessage(), e);
            cachedSettings = new AppSettings();
        }
        return cachedSettings;
    }

    public void saveSettings(AppSettings settings) {
        ensureSettingsDirExists();
        try {
            AppSettings toWrite = cloneWithEncryptedKey(settings); // Encrypt API key before writing to disk; keep original object untouched
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(new File(SETTINGS_FILE), toWrite);
            cachedSettings = settings; // cache keeps plaintext for in-memory use
            log.info("Settings saved to {}", SETTINGS_FILE);
        } catch (IOException e) {
            log.error("Failed to save settings to {}: {}", SETTINGS_FILE, e.getMessage(), e);
        }
    }

    private void ensureSettingsDirExists() {
        Path dirPath = Paths.get(SETTINGS_DIR);
        if (!Files.exists(dirPath)) {
            try {
                Files.createDirectories(dirPath);
                log.info("Created settings directory: {}", SETTINGS_DIR);
            } catch (IOException e) {
                log.error("Failed to create settings directory: {}", e.getMessage(), e);
            }
        }
    }

    public void updateEnabledState(boolean enabled) {
        AppSettings settings = loadSettings();
        settings.setEnabled(enabled);
        saveSettings(settings);
    }

    /**
     * Returns a shallow copy of settings with the API key encrypted.
     * The original {@code AppSettings} object (held in cache) keeps the
     * plaintext value so the UI does not need re-decryption after save.
     */
    private AppSettings cloneWithEncryptedKey(AppSettings src) {
        return AppSettings.builder()
                .ollamaApiKey(encryption.encrypt(src.getOllamaApiKey()))
                .externalServerUrl(src.getExternalServerUrl())
                .selectedModel(src.getSelectedModel())
                .gsiPortLocked(src.isGsiPortLocked())
                .dota2Path(src.getDota2Path())
                .autoStart(src.isAutoStart())
                .language(src.getLanguage())
                .gsiPort(src.getGsiPort())
                .enabled(src.isEnabled())
                .build();
    }

    public void resetModel() {
        AppSettings settings = loadSettings();
        settings.setSelectedModel(Strings.EMPTY);
        saveSettings(settings);
        log.info("Saved model selection reset");
    }
}

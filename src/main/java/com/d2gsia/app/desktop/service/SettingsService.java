package com.d2gsia.app.desktop.service;

import com.d2gsia.app.desktop.model.AppSettings;
import com.d2gsia.app.desktop.util.FolderUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.logging.log4j.util.Strings;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

@Slf4j
@Service
public class SettingsService {

    private final ApiKeyEncryption encryption;
    private final ObjectMapper objectMapper;
    private AppSettings cachedSettings;

    private final Path settingsDir;
    private final String settingsFile;

    public SettingsService(ApiKeyEncryption encryption,
                           ObjectMapper objectMapper) {
        this.encryption = encryption;
        this.objectMapper = objectMapper;

        settingsDir = FolderUtil.resolveApplicationDirectory("config", SettingsService.class);
        settingsFile = settingsDir + File.separator + "settings.json";
    }

    public AppSettings loadSettings() {
        return cachedSettings != null ? cachedSettings : loadFromDisk();
    }

    private AppSettings loadFromDisk() {
        File settingsFile = new File(this.settingsFile);
        if (!settingsFile.exists()) {
            log.info("No settings file found at {}, returning defaults", this.settingsFile);
            cachedSettings = new AppSettings();
            return cachedSettings;
        }

        try {
            cachedSettings = objectMapper.readValue(settingsFile, AppSettings.class);
            String decrypted = encryption.decrypt(cachedSettings.getOllamaApiKey()); // Decrypt API key — transparently handles legacy plaintext values
            cachedSettings.setOllamaApiKey(decrypted);
            log.info("Settings loaded from {}", this.settingsFile);
        } catch (IOException e) {
            log.error("Failed to load settings from {}: {}", this.settingsFile, e.getMessage(), e);
            cachedSettings = new AppSettings();
        }
        return cachedSettings;
    }

    public void saveSettings(AppSettings settings) {
        ensureSettingsDirExists();
        try {
            AppSettings toWrite = cloneWithEncryptedKey(settings); // Encrypt API key before writing to disk; keep original object untouched
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(new File(settingsFile), toWrite);
            cachedSettings = settings; // cache keeps plaintext for in-memory use
            log.info("Settings saved to {}", settingsFile);
        } catch (IOException e) {
            log.error("Failed to save settings to {}: {}", settingsFile, e.getMessage(), e);
        }
    }

    private void ensureSettingsDirExists() {
        if (!Files.exists(settingsDir)) {
            try {
                Files.createDirectories(settingsDir);
                log.info("Created settings directory: {}", settingsDir);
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
                .screenshotSaveEnabled(src.isScreenshotSaveEnabled())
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

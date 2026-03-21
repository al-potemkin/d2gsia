package com.d2gsia.app.desktop.service;

import javafx.beans.property.ObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;

@Slf4j
@Service
@RequiredArgsConstructor
public class LanguageService {

    public enum Lang {EN, UK}

    private final SettingsService settingsService;

    private final ObjectProperty<Lang> currentLang = new SimpleObjectProperty<>(Lang.EN);

    // Lazily loaded translation maps
    private Map<String, String> en;
    private Map<String, String> uk;

    // ─── Initialization ────────────────────────────────────────────────

    public void loadFromSettings() {
        ensureLoaded();
        try {
            String saved = settingsService.loadSettings().getLanguage();
            Lang lang = Lang.valueOf(saved);
            currentLang.set(lang);
            log.info("Language restored: {}", lang);
        } catch (Exception e) {
            log.warn("Could not restore language, defaulting to EN");
            currentLang.set(Lang.EN);
        }
    }

    public String get(String key) {
        ensureLoaded();
        Map<String, String> map = currentLang.get() == Lang.UK ? uk : en;
        String value = map.get(key);
        if (value == null) {
            value = en.get(key); // Fallback to EN if key missing in UK
        }
        if (value == null) {
            log.warn("Missing translation key '{}' for lang {}", key, currentLang.get());
            return key;
        }
        return value;
    }

    public void setLang(Lang lang) {
        log.info("Language set to {}", lang);
        currentLang.set(lang);
    }

    public Lang getLang() {
        return currentLang.get();
    }

    public ObjectProperty<Lang> langProperty() {
        return currentLang;
    }

    // ─── Loading ───────────────────────────────────────────────────────

    private void ensureLoaded() {
        if (en == null) {
            en = loadProperties("messages_en.properties");
        }
        if (uk == null) {
            uk = loadProperties("messages_uk.properties");
        }
    }

    private Map<String, String> loadProperties(String filename) {
        Properties props = new Properties();
        String path = "/" + filename;
        try (InputStream is = getClass().getResourceAsStream(path)) {
            if (is == null) {
                log.error("Translation file not found: {}", path);
                return new HashMap<>();
            }
            props.load(is);
            log.info("Loaded {} ({} keys)", filename, props.size());
        } catch (IOException e) {
            log.error("Failed to load {}: {}", filename, e.getMessage(), e);
        }
        Map<String, String> map = new HashMap<>();
        for (String key : props.stringPropertyNames()) {
            map.put(key, props.getProperty(key));
        }
        return map;
    }
}
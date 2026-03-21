package com.d2gsia.app.desktop.util;

import javafx.scene.Scene;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

@Slf4j
@UtilityClass
public class ReadFileUtil {

    public String loadResourceText(String path) {
        try (InputStream is = Objects.requireNonNull(
                ReadFileUtil.class.getClassLoader().getResourceAsStream(path), "Resource not found: " + path)
        ) {
            return new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read resource: " + path, e);
        }
    }

    public void loadCSS(Scene scene, Class<?> clazz) {
        try {
            scene.getStylesheets().add(loadCssFile(clazz));
        } catch (Exception e) {
            log.error("CSS load failed: {}", e.getMessage(), e);
        }
    }

    public String loadCssFile(Class<?> clazz) {
        return clazz.getResource("/styles/main.css").toExternalForm();
    }
}

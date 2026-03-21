package com.d2gsia.app.analyzer.service;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Slf4j
@Service
public class DebugImageService {
    @Value("${image.debug.enabled:false}")
    private boolean debugEnabled;

    @Value("${image.debug.save-path:./debug-images}")
    private String debugSavePath;

    private static final DateTimeFormatter TIMESTAMP_FMT = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS");

    public void saveDebugImage(byte[] imageBytes, CapturedImage prefix) {
        if (debugEnabled) {
            try {
                Path dir = Paths.get(debugSavePath);
                Files.createDirectories(dir);

                String filename = prefix.getFilePrefix() + LocalDateTime.now().format(TIMESTAMP_FMT) + ".jpg";
                Path filePath = dir.resolve(filename);
                Files.write(filePath, imageBytes);

                log.info("[DEBUG] The processed image is saved: {}", filePath.toAbsolutePath());
            } catch (IOException e) {
                log.warn("[DEBUG] Failed to save processed image: {}", e.getMessage());
            }
        }
    }

    @Getter
    @AllArgsConstructor
    public enum CapturedImage {
        NEW("new_"), PROCESSED("processed_");

        private final String filePrefix;
    }
}

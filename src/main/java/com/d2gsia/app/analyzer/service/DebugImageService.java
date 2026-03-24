package com.d2gsia.app.analyzer.service;

import com.d2gsia.app.desktop.util.FolderUtil;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

@Slf4j
@Service
public class DebugImageService {

    private static final DateTimeFormatter TIMESTAMP_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm");

    public void saveDebugImage(byte[] imageBytes, CapturedImage prefix, boolean screenshotSaveEnabled) {
        if (screenshotSaveEnabled) {
            try {
                Path dir = FolderUtil.resolveApplicationDirectory("screenshots", DebugImageService.class);
                Files.createDirectories(dir);

                String filename = prefix.getFilePrefix() + LocalDateTime.now().format(TIMESTAMP_FMT) + ".jpg";
                Path filePath = dir.resolve(filename);
                Files.write(filePath, imageBytes);

                log.info("[DEBUG] Image saved: {}", filePath.toAbsolutePath());
            } catch (IOException e) {
                log.warn("[DEBUG] Failed to save image: {}", e.getMessage());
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
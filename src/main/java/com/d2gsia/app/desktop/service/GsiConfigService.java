package com.d2gsia.app.desktop.service;

import com.d2gsia.app.desktop.model.GsiSetupResult;
import com.d2gsia.app.desktop.util.ReadFileUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
public class GsiConfigService {

    private static final String CFG_DIR_RELATIVE = "game" + File.separator + "dota" + File.separator + "cfg";
    private static final String GSI_FOLDER_NAME = "gamestate_integration";
    private static final String CFG_FILE_NAME = "gamestate_integration_d2gsia.cfg";
    private static final Pattern URI_PORT_PATTERN = Pattern.compile("(\"uri\"\\s+\"http://localhost:)(\\d+)(/)");

    /**
     * Validates that the folder has game/dota/cfg hierarchy.
     */
    public Optional<String> validateDota2Path(String folderPath) {
        if (folderPath == null || folderPath.isBlank()) {
            return Optional.of("notify.pathInvalid");
        }

        Path cfgDir = Paths.get(folderPath, CFG_DIR_RELATIVE);
        if (!Files.isDirectory(cfgDir)) {
            log.warn("Required directory not found: {}", cfgDir);
            return Optional.of("notify.pathInvalid");
        }
        log.info("Dota 2 path valid: {}", cfgDir);
        return Optional.empty();
    }

    /**
     * Creates gamestate_integration folder + cfg file. Returns extracted port.
     */
    public GsiSetupResult setupGsiConfig(String dota2FolderPath, String port) {
        String effectivePort = (port == null || port.isBlank()) ? "44444" : port;
        Path gsiDir = buildGsiDir(dota2FolderPath);
        Path cfgFile = gsiDir.resolve(CFG_FILE_NAME);

        try {
            Files.createDirectories(gsiDir);
            String content = buildCfgContent(effectivePort);
            Files.writeString(cfgFile, content);
            log.info("GSI config written: {}", cfgFile);

            String extracted = extractPortFromContent(content)
                    .orElse(effectivePort);
            return GsiSetupResult.success(cfgFile.toString(), extracted);
        } catch (IOException e) {
            log.error("Failed to create GSI config: {}", e.getMessage(), e);
            return GsiSetupResult.error("notify.cfgError");
        }
    }

    /**
     * Updates the port in an existing cfg file.
     * Called when user changes GSI Port field and presses Save.
     *
     * @return empty = success, present = error translation key
     */
    public Optional<String> updatePortInCfg(String dota2FolderPath, String newPort) {
        if (dota2FolderPath == null || dota2FolderPath.isBlank()) {
            return Optional.of("notify.cfgError");
        }

        Path cfgFile = buildGsiDir(dota2FolderPath).resolve(CFG_FILE_NAME);
        if (!Files.exists(cfgFile)) {
            log.warn("CFG file does not exist, cannot update port: {}", cfgFile);
            return Optional.of("notify.cfgError");
        }

        try {
            String content = Files.readString(cfgFile);
            String updated = URI_PORT_PATTERN.matcher(content)
                    .replaceAll("$1" + newPort + "$3");
            Files.writeString(cfgFile, updated);
            log.info("Updated port to {} in {}", newPort, cfgFile);
            return Optional.empty();
        } catch (IOException e) {
            log.error("Failed to update port in cfg: {}", e.getMessage(), e);
            return Optional.of("notify.cfgError");
        }
    }

    /**
     * Reads the port from an existing cfg file.
     * Used on startup and when the cfg file changes externally.
     */
    public Optional<String> readPortFromCfg(String dota2FolderPath) {
        if (dota2FolderPath == null || dota2FolderPath.isBlank()) {
            return Optional.empty();
        }

        Path cfgFile = buildGsiDir(dota2FolderPath).resolve(CFG_FILE_NAME);
        if (!Files.exists(cfgFile)) {
            log.debug("CFG file not found for port read: {}", cfgFile);
            return Optional.empty();
        }

        try {
            String content = Files.readString(cfgFile);
            return extractPortFromContent(content);
        } catch (IOException e) {
            log.error("Failed to read cfg file: {}", e.getMessage(), e);
            return Optional.empty();
        }
    }

    /**
     * Returns true if the cfg file exists for the given dota2 folder.
     */
    public boolean cfgExists(String dota2FolderPath) {
        if (dota2FolderPath == null || dota2FolderPath.isBlank()) {
            return false;
        }
        return Files.exists(buildGsiDir(dota2FolderPath).resolve(CFG_FILE_NAME));
    }

    // ─── Internals ────────────────────────────────────────────────────

    private Path buildGsiDir(String dota2FolderPath) {
        return Paths.get(dota2FolderPath, CFG_DIR_RELATIVE, GSI_FOLDER_NAME);
    }

    /**
     * Loads the cfg template from {@code examples/config.cfg} and replaces
     * the placeholder port with the actual configured port.
     */
    private String buildCfgContent(String port) {
        return ReadFileUtil.loadResourceText("examples/config.cfg")
                .replace("44444", port); // Replace the default port placeholder with the actual port
    }

    private Optional<String> extractPortFromContent(String content) {
        Matcher matcher = URI_PORT_PATTERN.matcher(content);
        if (matcher.find()) {
            log.debug("Extracted port: {}", matcher.group(2));
            return Optional.of(matcher.group(2));
        }
        return Optional.empty();
    }
}
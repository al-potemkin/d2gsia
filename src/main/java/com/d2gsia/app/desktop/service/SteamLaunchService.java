package com.d2gsia.app.desktop.service;

import com.d2gsia.app.desktop.model.SteamLaunchResult;
import com.d2gsia.app.desktop.util.VdfDocument;
import com.d2gsia.app.desktop.util.VdfDocument.VdfNode;
import lombok.extern.slf4j.Slf4j;
import org.apache.logging.log4j.util.Strings;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * Modifies Steam {@code localconfig.vdf} to add {@code -gamestateintegration}
 * to Dota 2 (AppID 570) launch options without touching the Steam GUI.
 *
 * <p>Flow when the user selects a valid Dota 2 folder:
 * <ol>
 *   <li>Derive {@code steamapps} directory from the provided path.</li>
 *   <li>Parse {@code steamapps/libraryfolders.vdf} → find Steam root directory.</li>
 *   <li>Enumerate {@code Steam/userdata/<id>/config/localconfig.vdf} for all users.</li>
 *   <li>For each file: navigate to {@code Software → Valve → Steam → apps → 570 → LaunchOptions}
 *       and append {@code -gamestateintegration} if not already present.</li>
 * </ol>
 */
@Slf4j
@Service
public class SteamLaunchService {

    private static final String DOTA2_APP_ID = "570";
    private static final String LAUNCH_PARAM = "-gamestateintegration";
    private static final String LIBRARY_FOLDERS = "libraryfolders.vdf";
    private static final String USERDATA_FOLDER = "userdata";
    private static final String STEAMAPPS_FOLDER = "steamapps";

    /**
     * Applies {@code -gamestateintegration} to all Steam users on this machine.
     *
     * @param dota2Path e.g. {@code C:\SteamLibrary\steamapps\common\dota 2 beta}
     * @return result describing what was done or what failed
     */
    public SteamLaunchResult applyLaunchParam(String dota2Path) {
        log.info("Applying {} for Dota 2, path: {}", LAUNCH_PARAM, dota2Path);

        // ── 1. steamapps directory ─────────────────────────────────────
        Path steamapps = resolveSteamapps(dota2Path);
        if (steamapps == null) {
            return SteamLaunchResult.fail("Could not locate 'steamapps' folder in: " + dota2Path);
        }

        // ── 2. Steam root from libraryfolders.vdf ──────────────────────
        Path steamRoot = findSteamRoot(steamapps);
        if (steamRoot == null) {
            return SteamLaunchResult.fail("Could not find Steam root directory via " + LIBRARY_FOLDERS + ". Path: " + steamapps);
        }
        log.info("Steam root: {}", steamRoot);

        // ── 3. Enumerate all userdata/<SteamID>/config/localconfig.vdf ──
        Path userdata = steamRoot.resolve(USERDATA_FOLDER);
        if (!Files.isDirectory(userdata)) {
            return SteamLaunchResult.fail("Steam userdata directory not found: " + userdata);
        }

        List<Path> localConfigs = findLocalConfigs(userdata);
        if (localConfigs.isEmpty()) {
            return SteamLaunchResult.fail("No localconfig.vdf files found under: " + userdata + "\nPlease add " + LAUNCH_PARAM + " to Dota 2 launch options manually.");
        }

        // ── 4. Patch each localconfig.vdf ──────────────────────────────
        List<String> modified = new ArrayList<>();
        boolean allReady = true;

        for (Path lcf : localConfigs) {
            try {
                boolean changed = patchLocalConfig(lcf);
                if (changed) {
                    modified.add(lcf.toString());
                }
                log.info("localconfig.vdf [{}]: {}", lcf, changed ? "patched" : "already set");
            } catch (IOException e) {
                log.error("Failed to patch {}: {}", lcf, e.getMessage(), e);
                allReady = false;
            }
        }

        if (!allReady) {
            return SteamLaunchResult.fail("Some localconfig.vdf files could not be modified. Please add " + LAUNCH_PARAM + " to Dota 2 launch options manually.");
        }
        log.info("Steam launch param result: alreadySet={}, modified={}", modified.isEmpty(), modified);
        return SteamLaunchResult.ok(modified, modified.isEmpty());
    }

    // ─── Path resolution ──────────────────────────────────────────────

    /**
     * Walks up from {@code dota2Path} to find the {@code steamapps} parent.
     * Example: {@code .../steamapps/common/dota 2 beta} → {@code .../steamapps}
     */
    private Path resolveSteamapps(String dota2Path) {
        Path path = Path.of(dota2Path).toAbsolutePath();

        while (path != null) { // Walk upward looking for a directory called "steamapps"
            if (path.getFileName() != null && path.getFileName().toString().equalsIgnoreCase(STEAMAPPS_FOLDER)) {
                return path;
            }

            Path sibling = path.resolveSibling(STEAMAPPS_FOLDER); // Also check if steamapps is a sibling of the current "common" dir
            if (Files.isDirectory(sibling) && sibling.getFileName().toString().equalsIgnoreCase(STEAMAPPS_FOLDER)) {
                return sibling;
            }
            path = path.getParent();
        }
        return null;
    }

    /**
     * Parses {@code steamapps/libraryfolders.vdf} to find the main Steam
     * installation directory (the one that contains the {@code userdata} folder).
     */
    private Path findSteamRoot(Path steamapps) {
        Path vdf = steamapps.resolve(LIBRARY_FOLDERS);
        if (!Files.exists(vdf)) {
            log.warn("{} not found", vdf);
            return null;
        }
        try {
            VdfNode root = VdfDocument.parse(vdf).roots() // libraryfolders.vdf has root key "libraryfolders"
                    .stream()
                    .filter(n -> n.key.equalsIgnoreCase("libraryfolders"))
                    .findFirst()
                    .orElse(null);
            if (root == null || !root.isObject()) {
                log.warn("libraryfolders root node not found in {}", vdf);
                return null;
            }

            for (VdfNode entry : root.children) {  // Each numbered entry has a "path" leaf; Steam root has "userdata" subdir
                Optional<String> pathOpt = entry.leafValue("path");
                if (pathOpt.isPresent()) {
                    Path candidate = Path.of(pathOpt.get());
                    if (Files.isDirectory(candidate.resolve(USERDATA_FOLDER))) {
                        return candidate;
                    }
                }
            }

            // Fallback: the steamapps parent itself may be the Steam root
            Path parent = steamapps.getParent();
            if (parent != null && Files.isDirectory(parent.resolve(USERDATA_FOLDER))) {
                return parent;
            }
        } catch (IOException e) {
            log.error("Error reading {}: {}", vdf, e.getMessage(), e);
        }
        return null;
    }

    /**
     * Returns all {@code localconfig.vdf} files under
     * {@code userdata/<id>/config/localconfig.vdf}.
     */
    private List<Path> findLocalConfigs(Path userdata) {
        List<Path> result = new ArrayList<>();
        try (Stream<Path> ids = Files.list(userdata)) {
            ids.filter(Files::isDirectory)
                    .forEach(idDir -> {
                        Path lcf = idDir.resolve("config").resolve("localconfig.vdf");
                        if (Files.isRegularFile(lcf)) {
                            log.debug("Found localconfig.vdf: {}", lcf);
                            result.add(lcf);
                        }
                    });
        } catch (IOException e) {
            log.error("Error listing userdata: {}", e.getMessage(), e);
        }
        return result;
    }

    // ─── Patch logic ──────────────────────────────────────────────────

    /**
     * Modifies a single {@code localconfig.vdf}.
     * Navigates: {@code Software → Valve → Steam → apps → 570 → LaunchOptions}
     *
     * @return {@code true} if the file was modified, {@code false} if already set
     */
    private boolean patchLocalConfig(Path lcf) throws IOException {
        Path backup = lcf.resolveSibling("localconfig.vdf.d2gsia.bak"); // Backup before modification
        if (!Files.exists(backup)) {
            Files.copy(lcf, backup, StandardCopyOption.REPLACE_EXISTING);
            log.debug("Backup created: {}", backup);
        }

        VdfDocument doc = VdfDocument.parse(lcf);
        VdfNode appsNode = resolveApps(doc);
        if (appsNode == null) {
            throw new IOException("Could not navigate to 'apps' node in: " + lcf);
        }

        VdfNode app570 = appsNode.objectOrCreate(DOTA2_APP_ID); // Get or create "570" node
        Optional<String> existing = app570.leafValue("LaunchOptions"); // Get or update LaunchOptions
        String current = existing.orElse(Strings.EMPTY);

        if (containsParam(current, LAUNCH_PARAM)) {
            log.debug("'{}' already present in {}", LAUNCH_PARAM, lcf);
            return false;
        }

        String updated = current.isBlank() ? LAUNCH_PARAM : current.trim() + " " + LAUNCH_PARAM;
        app570.setLeaf("LaunchOptions", updated);

        log.info("Set LaunchOptions='{}' in {}", updated, lcf);
        doc.write(lcf);
        return true;
    }

    /**
     * Resolves the {@code apps} object node using VDF layouts.
     * <p>
     * Modern: {@code UserLocalConfigStore → Software → Valve → Steam → apps}<br>
     * Legacy:  {@code Software → Valve → Steam → apps}
     */
    private VdfNode resolveApps(VdfDocument doc) {
        VdfNode store = doc.root("UserLocalConfigStore").orElse(null); // Try modern root: UserLocalConfigStore
        if (store != null && store.isObject()) {
            VdfNode apps = tryPath(store, "Software", "Valve", "Steam", "apps");
            if (apps != null) {
                return apps;
            }

            apps = tryPath(store, "apps"); // Some builds put apps directly: UserLocalConfigStore → apps
            if (apps != null) {
                return apps;
            }
        }

        VdfNode soft = doc.root("Software").orElse(null); // Try legacy: root node "Software"
        if (soft != null && soft.isObject()) {
            return tryPath(soft, "Valve", "Steam", "apps");
        }
        return null;
    }

    /**
     * Walks the node path, creating object nodes as needed.
     * Returns the final node, or {@code null} if any intermediate node is a leaf.
     */
    private VdfNode tryPath(VdfNode start, String... keys) {
        VdfNode current = start;
        for (String key : keys) {
            if (!current.isObject()) {
                return null;
            }
            current = current.objectOrCreate(key);
        }
        return current;
    }

    /**
     * Case-insensitive whole-word check for a launch parameter.
     */
    private boolean containsParam(String options, String param) {
        if (options == null || options.isBlank()) {
            return false;
        }

        for (String token : options.trim().split("\\s+")) { // Split on whitespace and compare each token
            if (token.equalsIgnoreCase(param)) {
                return true;
            }
        }
        return false;
    }
}
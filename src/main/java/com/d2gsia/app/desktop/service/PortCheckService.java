package com.d2gsia.app.desktop.service;

import lombok.extern.slf4j.Slf4j;
import org.apache.logging.log4j.util.Strings;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.Optional;

@Slf4j
@Service
public class PortCheckService {

    private static final String DOTA_2_APPLICATION_NAME = "dota2";
    private static final String STEAM_APPLICATION_NAME = "steam";

    /**
     * Checks whether the given port is available (not occupied by any process).
     *
     * @param port port number to check
     * @return true if the port is free
     */
    public boolean isPortAvailable(int port) {
        if (port < 1 || port > 65535) {
            return false;
        }

        try (ServerSocket serverSocket = new ServerSocket(port)) {
            serverSocket.setReuseAddress(true);
            log.debug("Port {} is available", port);
            return true;
        } catch (IOException e) {
            log.debug("Port {} is in use: {}", port, e.getMessage());
            return false;
        }
    }

    /**
     * Parses port string and checks availability.
     *
     * @return empty = port is free, present = error translation key
     */
    public Optional<String> validatePort(String portStr) {
        if (portStr == null || portStr.isBlank()) {
            return Optional.empty(); // port not configured yet, skip check
        }

        try {
            int port = Integer.parseInt(portStr.trim());
            if (port < 1024 || port > 49151) {
                log.warn("Port {} out of allowed range 1024–49151", port);
                return Optional.of("notify.portOutOfRange");
            }
            if (!isPortAvailable(port)) {
                log.warn("Port {} is already in use", port);
                return Optional.of(isDota2Running()
                        ? "notify.portInUseDota2"
                        : "notify.portInUse");
            }
            return Optional.empty();
        } catch (NumberFormatException e) {
            log.warn("Invalid port string: {}", portStr);
            return Optional.of("notify.portInvalid");
        }
    }

    /**
     * Attempts to detect if Dota 2 is currently running by looking for
     * dota2.exe (Windows) or dota2 (Linux/Mac) in the process list.
     */
    public boolean isDota2Running() {
        return isApplicationRunning(DOTA_2_APPLICATION_NAME);
    }

    /**
     * Attempts to detect if Steam is currently running by looking for
     * steam.exe (Windows) or steam (Linux/Mac) in the process list.
     */
    public boolean isSteamRunning() {
        return isApplicationRunning(STEAM_APPLICATION_NAME);
    }

    private boolean isApplicationRunning(String appName) {
        try {
            String os = System.getProperty("os.name", Strings.EMPTY).toLowerCase();
            ProcessBuilder processBuilder;
            if (os.contains("win")) {
                processBuilder = new ProcessBuilder("tasklist", "/FI", "IMAGENAME eq %s.exe".formatted(appName), "/NH");
            } else {
                processBuilder = new ProcessBuilder("pgrep", "-x", appName);
            }
            processBuilder.redirectErrorStream(true);

            Process process = processBuilder.start();
            String output = new String(process.getInputStream().readAllBytes());
            process.waitFor();

            boolean running = output.toLowerCase().contains(appName);
            log.debug("{} running: {}", appName, running);
            return running;
        } catch (Exception e) {
            log.debug("Could not check {} process: {}", appName, e.getMessage());
            return false;
        }
    }
}

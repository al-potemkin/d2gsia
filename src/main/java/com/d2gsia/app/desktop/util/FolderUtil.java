package com.d2gsia.app.desktop.util;

import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;

import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Slf4j
@UtilityClass
public class FolderUtil {
    /**
     * Resolves the debug output directory next to the running JAR / exe.
     * <p>
     * Priority:
     * <ol>
     *   <li>Directory containing the running JAR</li>
     *   <li>Fallback to {@code user.dir} if the JAR location cannot be determined
     *       (e.g. {@code mvn spring-boot:run} from IDE)</li>
     * </ol>
     */
    public Path resolveApplicationDirectory(String folderName, Class<?> clazz) {
        try {
            Path appPath = Path.of(
                    clazz
                            .getProtectionDomain()
                            .getCodeSource()
                            .getLocation()
                            .toURI()
            );
            Path applicationDirectory = appPath.toAbsolutePath().getParent();
            if (applicationDirectory != null && Files.isDirectory(applicationDirectory)) {
                log.debug("[DEBUG] App dir resolved: {}", applicationDirectory);
                return applicationDirectory.resolve(folderName);
            }
        } catch (URISyntaxException | NullPointerException e) {
            log.debug("[DEBUG] Could not resolve JAR location, falling back to user.dir: {}", e.getMessage());
        }
        return Paths.get(System.getProperty("user.dir")).resolve(folderName); // Fallback: working directory (dev / IDE run)
    }
}

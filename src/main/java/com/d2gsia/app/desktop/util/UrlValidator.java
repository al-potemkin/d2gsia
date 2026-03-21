package com.d2gsia.app.desktop.util;

import com.d2gsia.app.desktop.ui.ToastNotification;
import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;

import java.awt.*;
import java.net.URI;
import java.net.URISyntaxException;

@Slf4j
@UtilityClass
public final class UrlValidator {

    public boolean isValid(String url) {
        if (url != null && !url.isBlank()) {
            try {
                URI uri = new URI(url);
                boolean valid = uri.getScheme() != null
                        && (uri.getScheme().equalsIgnoreCase("http") || uri.getScheme().equalsIgnoreCase("https"))
                        && uri.getHost() != null
                        && !uri.getHost().isBlank();
                log.debug("URL validation for '{}': {}", url, valid);
                return valid;
            } catch (URISyntaxException e) {
                log.debug("URL '{}' is invalid: {}", url, e.getMessage());
            }
        }
        return false;
    }

    public void openUrl(String url, String toastErrorMessage) {
        log.info("Opening URL: {}", url);
        try {
            Desktop.getDesktop().browse(new URI(url));
        } catch (Exception e) {
            log.error("Failed to open URL {}: {}", url, e.getMessage(), e);
            ToastNotification.error(toastErrorMessage);
        }
    }
}

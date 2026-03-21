package com.d2gsia.app.desktop.model;

import lombok.AllArgsConstructor;
import lombok.Getter;
import org.apache.logging.log4j.util.Strings;

/**
 * Describes a single entry in the tray popup menu.
 * Use {@link #of} for clickable items and {@link #separator} for dividers.
 */
@Getter
@AllArgsConstructor
public final class PopupItem {

    private final String labelKey;
    private final boolean separator;
    private final Runnable action;

    public static PopupItem of(String labelKey, Runnable action) {
        return new PopupItem(labelKey, false, action);
    }

    public static PopupItem separator() {
        return new PopupItem(Strings.EMPTY, true, () -> {
        });
    }
}
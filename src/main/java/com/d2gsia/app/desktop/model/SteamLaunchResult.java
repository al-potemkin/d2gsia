package com.d2gsia.app.desktop.model;

import java.util.Collections;
import java.util.List;

public record SteamLaunchResult(boolean success, boolean alreadySet, List<String> modifiedFiles, String errorMessage) {
    public static SteamLaunchResult ok(List<String> files, boolean alreadySet) {
        return new SteamLaunchResult(true, alreadySet, files, null);
    }

    public static SteamLaunchResult fail(String msg) {
        return new SteamLaunchResult(false, false, Collections.emptyList(), msg);
    }
}
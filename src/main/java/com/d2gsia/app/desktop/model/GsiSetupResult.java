package com.d2gsia.app.desktop.model;

public record GsiSetupResult(boolean success, String cfgPath, String port, String errorKey) {
    public static GsiSetupResult success(String cfgPath, String port) {
        return new GsiSetupResult(true, cfgPath, port, null);
    }

    public static GsiSetupResult error(String errorKey) {
        return new GsiSetupResult(false, null, null, errorKey);
    }
}
package com.d2gsia.app.desktop.model;

import lombok.Data;

import java.net.URI;

@Data
public class ImageProcessingSettings {
    private static final String CLOUD = "-cloud";

    private int port;
    private String ollamaApiKey;
    private String selectedModel;
    private URI baseUrl;
    private boolean screenshotSaveEnabled;

    public ImageProcessingSettings(String port, String ollamaApiKey, String selectedModel, String externalServerUrl, boolean screenshotSaveEnabled) {
        this.port = Integer.parseInt(port);
        this.ollamaApiKey = ollamaApiKey;
        this.selectedModel = selectedModel.endsWith(CLOUD) ? selectedModel : selectedModel.concat(CLOUD);
        this.baseUrl = URI.create(externalServerUrl);
        this.screenshotSaveEnabled = screenshotSaveEnabled;
    }
}

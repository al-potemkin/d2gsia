package com.d2gsia.app.desktop.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.apache.logging.log4j.util.Strings;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AppSettings {

    private String ollamaApiKey = Strings.EMPTY;
    private String selectedModel = Strings.EMPTY;
    private String gsiPort = Strings.EMPTY;
    private String externalServerUrl = Strings.EMPTY;
    private String dota2Path = Strings.EMPTY;
    private boolean enabled = false;
    private boolean autoStart = false;
    private boolean screenshotSaveEnabled = false;
    private boolean gsiPortLocked = false;
    private String language = "EN";
}

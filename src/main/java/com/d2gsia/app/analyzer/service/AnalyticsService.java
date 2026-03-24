package com.d2gsia.app.analyzer.service;


import com.d2gsia.app.analyzer.model.DotaAnalyst;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * The integration component is the entry point for calling the screen analysis logic.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AnalyticsService {

    private final ScreenshotService screenshotService;
    private final ImageProcessingService imageProcessingService;
    private final OllamaPromtService ollamaPromtService;
    private final Dota2ValidationService validationService;

    public DotaAnalyst captureAndAnalyze(String ollamaApiKey, String model, boolean screenshotSaveEnabled) {
        log.info("=== Start screen analysis ===");

        // Step 1: Activates Dota 2 window and capture a screenshot while programmatically holding down the ~|` key
        byte[] base64Screenshot = screenshotService.captureScreenOnKeyHold(screenshotSaveEnabled);
        log.info("Screenshot captured successfully");

        // Step 2: Process and compress the image
        String compressedImage = imageProcessingService.process(base64Screenshot, screenshotSaveEnabled);
        log.info("Screenshot processed successfully");

        // Step 3: Send to Ollama and receive a response
        DotaAnalyst result = ollamaPromtService.analyzeScreenshot(ollamaApiKey, model, compressedImage);

        // Step 4: Validate the AI response
        validationService.validate(result.getTeams());

        log.info("=== Analysis complete: {} ===", result);
        return result;
    }
}

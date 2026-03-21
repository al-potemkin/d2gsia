package com.d2gsia.app.desktop.model;

import java.util.Collections;
import java.util.List;

/**
 * Result of an Ollama model list fetch operation.
 *
 * @param models   Fetched model names (empty on error)
 * @param errorKey Translation key for error message, null if successful
 */
public record OllamaFetchResult(List<String> models, String errorKey) {

    public boolean isSuccess() {
        return errorKey == null;
    }

    public static OllamaFetchResult success(List<String> models) {
        return new OllamaFetchResult(models, null);
    }

    public static OllamaFetchResult error(String errorKey) {
        return new OllamaFetchResult(Collections.emptyList(), errorKey);
    }
}

package com.d2gsia.app.desktop.service;

import com.d2gsia.app.desktop.model.OllamaFetchResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class OllamaModelRetrievalService {

    private static final String OLLAMA_TAGS_URL = "https://ollama.com/api/tags";
    private static final Duration REQUEST_TIMEOUT = Duration.ofSeconds(10);
    private List<String> cachedModels = null;

    private final ObjectMapper objectMapper;

    /**
     * Returns cached or freshly fetched models.
     */
    public List<String> getModels() {
        if (cachedModels == null) {
            OllamaFetchResult result = fetch();
            cachedModels = result.isSuccess() ? result.models() : Collections.emptyList();
        }
        log.debug("Returning {} cached models", cachedModels.size());
        return cachedModels;
    }

    /**
     * Fetches with full result metadata (used by startup and Refresh).
     */
    public OllamaFetchResult fetchWithResult() {
        log.info("Fetching Ollama models from {}", OLLAMA_TAGS_URL);
        OllamaFetchResult result = fetch();
        if (result.isSuccess()) {
            cachedModels = result.models();
            log.info("Fetched {} models", cachedModels.size());
        } else {
            log.warn("Fetch failed: {}", result.errorKey());
            cachedModels = Collections.emptyList();
        }
        return result;
    }

    /**
     * Clears cache and re-fetches.
     */
    public OllamaFetchResult refreshWithResult() {
        log.info("Refreshing Ollama models cache");
        cachedModels = null;
        return fetchWithResult();
    }

    // ─── Internal Fetch ────────────────────────────────────────────────

    private OllamaFetchResult fetch() {
        try {
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(REQUEST_TIMEOUT)
                    .build();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(OLLAMA_TAGS_URL))
                    .timeout(REQUEST_TIMEOUT)
                    .GET()
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() == HttpStatus.OK.value()) {
                List<String> models = parseModelNames(response.body());
                return OllamaFetchResult.success(models);
            }
            log.warn("Ollama API returned HTTP {}", response.statusCode());
        } catch (IOException e) {
            log.error("Network error fetching models: {}", e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.error("Fetch interrupted: {}", e.getMessage());
        }
        return OllamaFetchResult.error("notify.fetchError");
    }

    private List<String> parseModelNames(String json) {
        List<String> names = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode models = root.path("models");
            if (models.isArray()) {
                for (JsonNode model : models) {
                    String name = model.path("name").asText(null);
                    if (name != null && !name.isBlank()) {
                        names.add(name);
                    }
                }
            }
        } catch (IOException e) {
            log.error("Failed to parse Ollama JSON: {}", e.getMessage());
        }
        return names;
    }
}

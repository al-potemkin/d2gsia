package com.d2gsia.app.analyzer.service;

import com.d2gsia.app.analyzer.config.OllamaRestClientBuilder;
import com.d2gsia.app.analyzer.model.DotaAnalyst;
import com.d2gsia.app.analyzer.model.Player;
import com.d2gsia.app.analyzer.model.Team;
import com.d2gsia.app.analyzer.model.ollama.request.ChatCompletionRequest;
import com.d2gsia.app.analyzer.model.ollama.request.ChatMessage;
import com.d2gsia.app.analyzer.model.ollama.request.ContentPart;
import com.d2gsia.app.analyzer.model.ollama.request.ImageUrl;
import com.d2gsia.app.analyzer.model.ollama.response.ChatCompletionResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Service for interacting with the Ollama Cloud API (OpenAI-compatible).
 * <p>
 * Endpoint: {@code POST https://ollama.com/v1/chat/completions}
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class OllamaPromtService {

    private static final int EXPECTED_TEAMS = 2;
    private static final int EXPECTED_PLAYERS_PER_TEAM = 5;

    @Value("${ollama.prompt-file}")
    private String promptFile;

    private String systemPrompt;

    private final OllamaRestClientBuilder ollamaRestClient;
    private final ObjectMapper objectMapper;

    /**
     * Loads the prompt text from a file in the classpath when the application starts.
     */
    @PostConstruct
    void loadPrompt() {
        try {
            ClassPathResource resource = new ClassPathResource(promptFile);
            systemPrompt = resource.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new RuntimeException("Failed to load prompt from classpath");
        }
        log.info("Prompt loaded from classpath: {}", promptFile);
    }

    /**
     * Parses a screenshot via Ollama Cloud and returns a structured result.
     *
     * @param base64Image - base64-encoded PNG image (without the data URI prefix)
     * @return the parsed result
     */
    public DotaAnalyst analyzeScreenshot(String ollamaApiKey, String model, String base64Image) {
        log.info("Sending a screenshot to Ollama Cloud (model: {})", model);

        ChatCompletionRequest request = buildRequest(model, base64Image);
        ChatCompletionResponse response = ollamaRestClient.ollamaRestClient(ollamaApiKey)
                .post()
                .uri("/chat/completions")
                .body(request)
                .retrieve()
                .body(ChatCompletionResponse.class);

        if (response == null || response.getChoices() == null || response.getChoices().isEmpty()) {
            throw new IllegalStateException("Ollama Cloud returned an empty response.");
        }

        String rawContent = response.getChoices().getFirst().getMessage().getContent();
        return parseAndValidate(rawContent);
    }

    /**
     * Constructs an OpenAI-compatible multimodal request.
     * The image is passed as a data URI in the {@code image_url.url} field.
     */
    private ChatCompletionRequest buildRequest(String model, String base64Image) {
        ContentPart textPart = ContentPart.builder()
                .type("text")
                .text(systemPrompt)
                .build();

        ContentPart imagePart = ContentPart.builder()
                .type("image_url")
                .imageUrl(ImageUrl.builder()
                        .url("data:image/png;base64," + base64Image)
                        .build())
                .build();

        ChatMessage userMessage = ChatMessage.builder()
                .role("user")
                .content(List.of(textPart, imagePart))
                .build();

        return ChatCompletionRequest.builder()
                .model(model)
                .stream(false)
                .messages(List.of(userMessage))
                .build();
    }

    /**
     * Deserializes the model's JSON response into {@code DotaAnalyst} and strictly validates the structure.
     */
    private DotaAnalyst parseAndValidate(String rawContent) {
        log.info("Extracted JSON:\n{}", rawContent);
        try {
            DotaAnalyst teams = objectMapper.readValue(rawContent, new TypeReference<>() {
            });
            validateAiOutput(teams.getTeams());
            return teams;
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize model response in DotaAnalyst: " + e.getMessage());
        }
    }

    /**
     * Checks that the list contains exactly 2 teams and each has exactly 5 players.
     */
    private void validateAiOutput(List<Team> teams) {
        if (teams == null || teams.size() != EXPECTED_TEAMS) {
            throw new IllegalStateException(
                    "Expected %d commands, received: %d".formatted(
                            EXPECTED_TEAMS, teams == null ? 0 : teams.size()));
        }

        teams.forEach(team -> {
            List<Player> players = team.getPlayers();
            if (players == null || players.size() != EXPECTED_PLAYERS_PER_TEAM) {
                throw new IllegalStateException(
                        "Team [%s]: expected %d players, received: %d".formatted(
                                team.getTeamSide(), EXPECTED_PLAYERS_PER_TEAM,
                                players == null ? 0 : players.size()));
            }
        });
    }
}
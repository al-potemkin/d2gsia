package com.d2gsia.app.analyzer.model.ollama.request;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class ChatCompletionRequest {
    /**
     * Cloud model name, e.g. qwen3-vl:235b-cloud
     */
    private String model;
    /**
     * stream=false — receive the full response in one go
     */
    private boolean stream;
    private List<ChatMessage> messages;
}

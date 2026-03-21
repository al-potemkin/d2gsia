package com.d2gsia.app.analyzer.model.ollama.request;

import lombok.Builder;
import lombok.Getter;

import java.util.List;

@Getter
@Builder
public class ChatMessage {
    /**
     * "user" | "assistant" | "system"
     */
    private String role;
    /**
     * For multimodal requests, content is a list of blocks:
     * text block + image_url block (base64 data URI).
     */
    private List<ContentPart> content;
}

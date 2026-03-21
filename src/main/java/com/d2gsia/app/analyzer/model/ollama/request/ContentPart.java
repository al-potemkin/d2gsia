package com.d2gsia.app.analyzer.model.ollama.request;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class ContentPart {
    /**
     * "text" or "image_url"
     */
    private String type;
    /**
     * Filled in if type="text"
     */
    private String text;
    /**
     * Filled in if type="image_url"
     */
    @JsonProperty("image_url")
    private ImageUrl imageUrl;
}

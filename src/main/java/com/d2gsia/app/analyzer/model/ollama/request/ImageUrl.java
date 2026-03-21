package com.d2gsia.app.analyzer.model.ollama.request;

import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class ImageUrl {
    /**
     * base64-encoded image in data URI format
     */
    private String url;
}

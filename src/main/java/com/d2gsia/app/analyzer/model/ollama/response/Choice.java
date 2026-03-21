package com.d2gsia.app.analyzer.model.ollama.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class Choice {
    private int index;
    private ResponseMessage message;

    @JsonProperty("finish_reason")
    private String finishReason;
}

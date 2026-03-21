package com.d2gsia.app.analyzer.feign.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MatchEndRequest {
    private String matchId;
    private String teamWon;
}

package com.d2gsia.app.analyzer.feign.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MatchStartRequest {
    private String matchId;
    private List<Team> teams;
    private String predictionComment;
    private String memeComment;

    @Data
    @Builder
    public static class Team {
        private String teamSide;
        private List<Player> players;

        @Data
        @Builder
        public static class Player {
            private String nickname;
            private String character;
        }
    }
}

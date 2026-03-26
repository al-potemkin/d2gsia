package com.d2gsia.app.analyzer.listener;

import com.d2gsia.app.analyzer.feign.TelegramBotFeign;
import com.d2gsia.app.analyzer.feign.mapper.FeignMapper;
import com.d2gsia.app.analyzer.feign.request.MatchEndRequest;
import com.d2gsia.app.analyzer.model.DotaAnalyst;
import com.d2gsia.app.analyzer.service.AnalyticsService;
import com.github.mrbean355.dota2.gamestate.PlayingGameState;
import com.github.mrbean355.dota2.map.MatchState;
import com.github.mrbean355.dota2.map.PlayingMap;
import com.github.mrbean355.dota2.map.Team;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * GSI event listener in game mode.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlayingGameStateListener {

    private final Set<String> activeMatchIds = ConcurrentHashMap.newKeySet();

    private final AnalyticsService analyticsService;
    private final TelegramBotFeign telegramBotFeign;
    private final FeignMapper feignMapper;

    public synchronized void onGameStateUpdate(PlayingGameState gameState, String ollamaApiKey, String model, URI feignClientPath, boolean screenshotSaveEnabled) {
        if (gameState == null || gameState.getMap() == null) {
            throw new RuntimeException("Match state not provided by client");
        }

        PlayingMap playingMap = gameState.getMap();
        if (Objects.equals(playingMap.getMatchState(), MatchState.PreGame)) {
            analyzeMatchHeroes(playingMap.getMatchId(), ollamaApiKey, model, feignClientPath, screenshotSaveEnabled);
        }
        if (Objects.equals(playingMap.getMatchState(), MatchState.PostGame)) {
            reportResultsOfMatch(playingMap.getMatchId(), playingMap.getWinningTeam(), feignClientPath);
        }
    }

    private void analyzeMatchHeroes(String matchId, String ollamaApiKey, String model, URI feignClientPath, boolean screenshotSaveEnabled) {
        if (matchId != null && !activeMatchIds.contains(matchId)) {
            activeMatchIds.add(matchId);
            DotaAnalyst gameInfo = analyticsService.captureAndAnalyze(ollamaApiKey, model, screenshotSaveEnabled);
            log.info("PlayingGameStateListener, matchId: {}, PreGame: {}", matchId, gameInfo);
            telegramBotFeign.startVote(feignClientPath, feignMapper.toMatchStartRequest(gameInfo, matchId));
        }

    }

    private void reportResultsOfMatch(String matchId, Team winningTeam, URI feignClientPath) {
        if (matchId != null && activeMatchIds.contains(matchId)) {
            log.info("PlayingGameStateListener, matchId: {}, PostGame: {}", matchId, winningTeam.name());
            activeMatchIds.remove(matchId);
            telegramBotFeign.summarizeVote(
                    feignClientPath,
                    MatchEndRequest.builder()
                            .matchId(matchId)
                            .teamWon(winningTeam.name())
                            .build()
            );
        }
    }
}

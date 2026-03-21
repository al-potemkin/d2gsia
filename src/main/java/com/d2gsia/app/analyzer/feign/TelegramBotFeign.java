package com.d2gsia.app.analyzer.feign;

import com.d2gsia.app.analyzer.feign.request.MatchEndRequest;
import com.d2gsia.app.analyzer.feign.request.MatchStartRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

import java.net.URI;

@FeignClient(name = "${feign.clients.porcelain-shutter-service.name}")
public interface TelegramBotFeign {

    @PostMapping("/api/vote/start")
    void startVote(
            URI baseUrl,
            @RequestBody MatchStartRequest matchStart
    );

    @PostMapping("/api/vote/summarize")
    void summarizeVote(
            URI baseUrl,
            @RequestBody MatchEndRequest matchEnd
    );
}

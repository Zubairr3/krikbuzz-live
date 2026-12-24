package com.krikbuzz.live.prediction.controller;

import com.krikbuzz.live.prediction.dto.PredictionDtos.LeaderboardResponse;
import com.krikbuzz.live.prediction.dto.PredictionDtos.MyPredictionsResponse;
import com.krikbuzz.live.prediction.dto.PredictionDtos.NextOverDto;
import com.krikbuzz.live.prediction.dto.PredictionDtos.PlacePredictionRequest;
import com.krikbuzz.live.prediction.dto.PredictionDtos.PredictionDto;
import com.krikbuzz.live.prediction.service.PredictionService;
import com.krikbuzz.live.security.AuthUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Predictions and the leaderboard. Placing a prediction needs a login (every non-GET /api route does);
 * the leaderboard and "next over" are public, like the rest of the match; "mine" needs a login (see
 * SecurityConfig).
 */
@RestController
@RequestMapping("/api/matches")
public class PredictionController {

    private final PredictionService service;

    public PredictionController(PredictionService service) {
        this.service = service;
    }

    @PostMapping("/{id}/predictions")
    public ResponseEntity<PredictionDto> place(@PathVariable String id,
                                               @Valid @RequestBody PlacePredictionRequest request,
                                               @AuthenticationPrincipal AuthUser fan) {
        PredictionDto created = service.place(id, fan, request.innings(), request.over(), request.bucket());
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /** The first over that can still be predicted. */
    @GetMapping("/{id}/predictions/next")
    public NextOverDto next(@PathVariable String id) {
        return service.next(id);
    }

    @GetMapping("/{id}/predictions/mine")
    public MyPredictionsResponse mine(@PathVariable String id, @AuthenticationPrincipal AuthUser fan) {
        return service.mine(id, fan);
    }

    @GetMapping("/{id}/leaderboard")
    public LeaderboardResponse leaderboard(@PathVariable String id) {
        return service.leaderboard(id);
    }
}
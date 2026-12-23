package com.krikbuzz.live.match.controller;

import com.krikbuzz.live.match.dto.MatchDtos.BallDto;
import com.krikbuzz.live.match.dto.MatchDtos.BallsResponse;
import com.krikbuzz.live.match.dto.MatchDtos.MatchDto;
import com.krikbuzz.live.match.dto.MatchDtos.ScoreboardResponse;
import java.util.List;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.repository.MatchRepository;
import com.krikbuzz.live.match.service.BallService;
import com.krikbuzz.live.match.service.ScoreService;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;


import com.krikbuzz.live.match.dto.MatchDtos;
@RestController
@RequestMapping("/api/matches")
public class MatchController {

    private final MatchRepository matches;
    private final BallService ballService;
    private final ScoreService scoreService;

    public MatchController(MatchRepository matches, BallService ballService, ScoreService scoreService) {
        this.matches = matches;
        this.ballService = ballService;
        this.scoreService = scoreService;
    }

    @GetMapping
    public List<MatchDto> list() {
        return matches.findAll().stream().map(MatchDto::from).toList();
    }

    /** Every ball after {@code since}, oldest first. since=0 (the default) returns the whole match. */
    @GetMapping("/{id}/balls")
    public BallsResponse balls(@PathVariable String id, @RequestParam(defaultValue = "0") long since) {
        requireMatch(id);
        if (since < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "since must be 0 or greater");
        }
        return new BallsResponse(ballService.after(id, since).stream().map(BallDto::from).toList());
    }

    @GetMapping("/{id}/scoreboard")
    public ScoreboardResponse scoreboard(@PathVariable String id) {
        Match match = requireMatch(id);
        Optional<Ball> last = ballService.latest(id);
        int round = last.map(Ball::getRoundNo).orElse(1);
        long lastSeq = last.map(Ball::getSeq).orElse(0L);
        List<Ball> balls = ballService.inRound(id, round); // only the current round is scored
        return new ScoreboardResponse(id, match.getStatus(), round, lastSeq, scoreService.compute(balls));
    }

    private Match requireMatch(String id) {
        return matches.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Match not found"));
    }
}

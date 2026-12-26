package com.krikbuzz.live.match.controller;

import com.krikbuzz.live.match.dto.MatchDtos.BallDto;
import com.krikbuzz.live.match.dto.MatchDtos.BallsResponse;
import com.krikbuzz.live.match.dto.MatchDtos.MatchDto;
import com.krikbuzz.live.match.dto.MatchDtos.ScoreboardResponse;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.service.BallService;
import com.krikbuzz.live.match.service.MatchService;
import com.krikbuzz.live.match.service.ScoreService;
import com.krikbuzz.live.match.service.InningsSummaryService;
import java.util.List;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/matches")
public class MatchController {

    /** The most balls one /balls response returns. Clients page forward with since=<last seq>. */
    static final int MAX_BALLS_PER_RESPONSE = 5000;

    private final MatchService matchService;
    private final BallService ballService;
    private final ScoreService scoreService;
    private final InningsSummaryService summaries;

    public MatchController(MatchService matchService, BallService ballService, ScoreService scoreService,
                           InningsSummaryService summaries) {
        this.matchService = matchService;
        this.ballService = ballService;
        this.scoreService = scoreService;
        this.summaries = summaries;
    }

    @GetMapping
    public List<MatchDto> list() {
        return matchService.list().stream().map(MatchDto::from).toList();
    }

    /** Up to 5000 balls after {@code since}, oldest first. since=0 (the default) starts from the beginning. */
    @GetMapping("/{id}/balls")
    public BallsResponse balls(@PathVariable String id, @RequestParam(defaultValue = "0") long since) {
        matchService.require(id);
        if (since < 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "since must be 0 or greater");
        }
        return new BallsResponse(ballService.page(id, since, MAX_BALLS_PER_RESPONSE).stream()
                .map(BallDto::from).toList());
    }

    @GetMapping("/{id}/scoreboard")
    public ScoreboardResponse scoreboard(@PathVariable String id) {
        Match match = matchService.require(id);
        Optional<Ball> last = ballService.latest(id);
        int round = last.map(Ball::getRoundNo).orElse(1);
        long lastSeq = last.map(Ball::getSeq).orElse(0L);
        List<Ball> balls = ballService.inRound(id, round); // only the current round is scored
        return new ScoreboardResponse(id, match.getStatus(), round, lastSeq, scoreService.compute(balls));
    }

    @GetMapping("/{id}/innings/{round}/{innings}/summary")
    public InningsSummaryService.Summary summary(@PathVariable String id, @PathVariable int round,
                                                  @PathVariable int innings) {
        if (round < 1 || innings < 1 || innings > 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "round must be positive and innings must be 1 or 2");
        }
        return summaries.get(id, round, innings);
    }
}

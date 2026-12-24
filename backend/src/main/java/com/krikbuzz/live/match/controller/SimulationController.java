package com.krikbuzz.live.match.controller;

import com.krikbuzz.live.simulator.MatchSimulator;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;


import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.service.MatchService;
import com.krikbuzz.live.match.service.BallService;
/**
 * Admin-only. The role check lives in SecurityConfig (POST /api/matches/&#42;/simulate requires ADMIN),
 * so it is enforced before this method runs.
 *
 * <ul>
 *   <li>{@code POST /api/matches/{id}/simulate}: make sure the live simulator is running for the match.</li>
 *   <li>{@code POST /api/matches/{id}/simulate?balls=N}: bowl exactly N deliveries right now (1 to 120)
 *       and do not start the scheduler. Handy for demos and tests.</li>
 * </ul>
 */
@RestController
@RequestMapping("/api/matches")
public class SimulationController {

    static final int MAX_BALLS_PER_CALL = 120;

    private final MatchService matchService;
    private final BallService ballService;
    private final MatchSimulator simulator;

    public SimulationController(MatchService matchService, BallService ballService, MatchSimulator simulator) {
        this.matchService = matchService;
        this.ballService = ballService;
        this.simulator = simulator;
    }

    @PostMapping("/{id}/simulate")
    public Map<String, Object> simulate(@PathVariable String id, @RequestParam(defaultValue = "0") int balls) {
        if (!matchService.exists(id)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Match not found");
        }
        if (balls < 0 || balls > MAX_BALLS_PER_CALL) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "balls must be between 0 and " + MAX_BALLS_PER_CALL);
        }

        boolean startedNow = false;
        if (balls == 0) {
            startedNow = simulator.start(id);
        } else {
            for (int i = 0; i < balls; i++) {
                simulator.advance(id);
            }
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("matchId", id);
        body.put("running", simulator.isRunning(id));
        body.put("startedNow", startedNow);
        body.put("appended", balls);
        body.put("lastSeq", ballService.latest(id).map(Ball::getSeq).orElse(0L));
        return body;
    }
}
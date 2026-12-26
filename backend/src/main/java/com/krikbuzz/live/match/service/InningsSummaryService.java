package com.krikbuzz.live.match.service;

import com.krikbuzz.live.ai.AiClient;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.entity.Match;
import com.krikbuzz.live.match.repository.MatchRepository;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Service;

/** Builds three highlights only from persisted delivery facts; AI may phrase facts but cannot add them. */
@Service
public class InningsSummaryService {
    public record Summary(String matchId, int round, int innings, int runs, int wickets,
                          String overs, List<String> highlights, boolean complete) { }

    private final BallService balls;
    private final MatchRepository matches;
    private final ScoreService scores;
    private final AiClient ai;

    public InningsSummaryService(BallService balls, MatchRepository matches, ScoreService scores, AiClient ai) {
        this.balls = balls; this.matches = matches; this.scores = scores; this.ai = ai;
    }

    public Summary get(String matchId, int round, int innings) {
        Match match = matches.findById(matchId).orElseThrow(() -> new IllegalArgumentException("Unknown match: " + matchId));
        List<Ball> inningsBalls = balls.inRound(matchId, round).stream().filter(b -> b.getInnings() == innings).toList();
        if (inningsBalls.isEmpty()) throw new IllegalArgumentException("No deliveries recorded for this innings");
        ScoreService.InningsScore score = scores.compute(inningsBalls).getFirst();
        boolean complete = score.legalBalls() >= match.getMaxOvers() * 6 || score.wickets() >= 10;
        if (innings == 2) {
            int target = balls.inRound(matchId, round).stream().filter(b -> b.getInnings() == 1).mapToInt(Ball::totalRuns).sum();
            complete |= score.runs() > target;
        }
        Map<String, Integer> batRuns = new TreeMap<>();
        Map<String, Integer> fours = new TreeMap<>();
        Map<String, Integer> sixes = new TreeMap<>();
        for (Ball b : inningsBalls) {
            batRuns.merge(b.getBatter(), b.getRuns(), Integer::sum);
            if (b.getRuns() == 4) fours.merge(b.getBatter(), 1, Integer::sum);
            if (b.getRuns() == 6) sixes.merge(b.getBatter(), 1, Integer::sum);
        }
        String top = batRuns.entrySet().stream().max(Map.Entry.comparingByValue()).map(e -> e.getKey()+" scored "+e.getValue()).orElse("No batter runs recorded");
        String boundaries = fours.entrySet().stream().map(e -> e.getKey()+" hit "+e.getValue()+" four(s)").findFirst().orElse("No fours recorded");
        String maximums = sixes.entrySet().stream().map(e -> e.getKey()+" hit "+e.getValue()+" six(es)").findFirst().orElse("No sixes recorded");
        List<String> highlights = List.of("Innings total: "+score.runs()+"/"+score.wickets()+" in "+score.overs()+" overs.", top+" runs off the bat.", boundaries+"; "+maximums+".");
        if (ai.isConfigured()) {
            String instruction = "Write three concise cricket highlight lines using only the supplied score facts. Preserve every number and name exactly; add no fact. Return 3 lines.";
            List<String> grounded = highlights;
            try {
                var phrased = ai.complete(instruction, String.join("\n", grounded));
                if (phrased.isPresent()) {
                List<String> lines = phrased.get().lines().map(String::trim).filter(s -> !s.isBlank()).limit(3).toList();
                if (lines.size() == 3 && lines.stream().allMatch(line -> grounded.stream().anyMatch(f -> line.toLowerCase().contains(f.toLowerCase())))) highlights = lines;
                }
            } catch (RuntimeException exception) {
                // Deterministic score facts remain available when the provider is unavailable or times out.
            }
        }
        return new Summary(matchId, round, innings, score.runs(), score.wickets(), score.overs(), highlights, complete);
    }
}

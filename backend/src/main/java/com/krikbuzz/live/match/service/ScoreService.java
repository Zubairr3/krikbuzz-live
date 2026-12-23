package com.krikbuzz.live.match.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Component;


import com.krikbuzz.live.match.entity.Ball;
/** Derives the scoreboard from stored balls. Pure: no database access, so it is easy to test. */
@Component
public class ScoreService {

    public record InningsScore(int innings, int runs, int wickets, int legalBalls, String overs, double runRate) {
    }

    public List<InningsScore> compute(List<Ball> balls) {
        Map<Integer, List<Ball>> byInnings = new TreeMap<>();
        for (Ball b : balls) {
            byInnings.computeIfAbsent(b.getInnings(), k -> new ArrayList<>()).add(b);
        }
        List<InningsScore> result = new ArrayList<>();
        byInnings.forEach((innings, list) -> result.add(score(innings, list)));
        return result;
    }

    private InningsScore score(int innings, List<Ball> list) {
        int runs = 0;
        int wickets = 0;
        int legal = 0;
        for (Ball b : list) {
            runs += b.totalRuns();
            if (b.isWicket()) {
                wickets++;
            }
            if (b.isLegal()) {
                legal++;
            }
        }
        return new InningsScore(innings, runs, wickets, legal, oversLabel(legal), runRate(runs, legal));
    }

    /** 21 legal balls is 3.3 overs (not 3.5 or 3.21). */
    public static String oversLabel(int legalBalls) {
        return (legalBalls / 6) + "." + (legalBalls % 6);
    }

    /** Runs per over, to two decimals; 0 before the first legal ball. */
    public static double runRate(int runs, int legalBalls) {
        if (legalBalls == 0) {
            return 0.0;
        }
        return BigDecimal.valueOf(runs * 6.0 / legalBalls).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }
}

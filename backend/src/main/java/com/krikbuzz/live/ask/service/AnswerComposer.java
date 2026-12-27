package com.krikbuzz.live.ask.service;

import com.krikbuzz.live.ask.dto.AskDtos.AskResponse;
import com.krikbuzz.live.ask.service.QuestionClassifier.Question;
import com.krikbuzz.live.ask.service.QuestionClassifier.Topic;
import com.krikbuzz.live.match.entity.Ball;
import com.krikbuzz.live.match.entity.ExtraType;
import com.krikbuzz.live.match.service.ScoreService;
import com.krikbuzz.live.match.service.ScoreService.InningsScore;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Turns a classified question into a sentence using ONLY the stored balls of the current round.
 * Every number in an answer is computed here; nothing is written by an AI. Anything the data can not
 * answer gets a refusal with grounded=false.
 */
@Component
public class AnswerComposer {

    static final String CANT_FIND = "I can't find that in this match's recorded data.";

    private final ScoreService scores;

    public AnswerComposer(ScoreService scores) {
        this.scores = scores;
    }

    /** @param balls the balls of the current round, oldest first */
    public AskResponse compose(Question q, List<Ball> balls) {
        return compose(q, balls, null, null, 20);
    }

    public AskResponse compose(Question q, List<Ball> balls, String teamA, String teamB) {
        return compose(q, balls, teamA, teamB, 20);
    }

    public AskResponse compose(Question q, List<Ball> balls, String teamA, String teamB, int maxOvers) {
        String topic = q.topic().name();
        switch (q.topic()) {
            case FUTURE:
                return refuse(topic, "I only answer from balls already bowled, so I can't predict what will happen.");
            case UNKNOWN_PLAYER:
                return refuse(topic, "I can't find that player in this match's recorded data.");
            case UNSUPPORTED:
                return refuse(topic, CANT_FIND);
            default:
                break;
        }
        if (balls.isEmpty()) {
            return new AskResponse("No balls have been bowled yet in this match.", true, topic);
        }
        List<InningsScore> all = scores.compute(balls);
        int latest = all.get(all.size() - 1).innings();
        int innings = q.innings() == null ? latest : q.innings();
        Optional<InningsScore> score = all.stream().filter(s -> s.innings() == innings).findFirst();
        List<Ball> inInnings = balls.stream().filter(b -> b.getInnings() == innings).toList();

        switch (q.topic()) {
            case SCORE:
                return score.map(s -> ok(topic, "Innings " + innings + ": " + s.runs() + "/" + s.wickets()
                        + " after " + s.overs() + " overs.")).orElseGet(() -> notStarted(topic, innings));
            case WICKETS:
                return score.map(s -> ok(topic, "Innings " + innings + ": " + plural(s.wickets(), "wicket")
                        + " down.")).orElseGet(() -> notStarted(topic, innings));
            case OVERS:
                return score.map(s -> ok(topic, "Innings " + innings + ": " + s.overs() + " overs bowled."))
                        .orElseGet(() -> notStarted(topic, innings));
            case CURRENT_INNINGS:
                return ok(topic, "The current innings is innings " + innings + ".");
            case CURRENT_TEAM:
                if (teamA == null || teamB == null) {
                    return refuse(topic, CANT_FIND);
                }
                return ok(topic, "Innings " + innings + ", " + (innings == 1 ? teamA : teamB)
                        + " are batting.");
            case CURRENT_BATTERS:
                return currentBatters(topic, innings, inInnings);
            case CURRENT_BOWLER:
                return inInnings.isEmpty() ? notStarted(topic, innings)
                        : ok(topic, "Crease state is not stored, so I cannot confirm the current bowler. "
                                + "The latest recorded bowler is "
                                + inInnings.get(inInnings.size() - 1).getBowler() + ".");
            case RUN_RATE:
                return score.map(s -> ok(topic, "Innings " + innings + " run rate is " + s.runRate()
                        + " runs per over.")).orElseGet(() -> notStarted(topic, innings));
            case RUN_RATE_COMPARISON:
                return runRateComparison(topic, all, teamA, teamB);
            case REQUIRED_RUN_RATE:
                return requiredRunRate(topic, balls, all, maxOvers);
            case OVERS_REMAINING:
                return oversRemaining(topic, score, innings, maxOvers);
            case HIGHEST_TEAM_SCORE:
                return highestTeamScore(topic, all);
            case TOP_BOWLER:
                return topBowler(topic, balls);
            case TOP_SIXES:
                return topBoundaryPlayer(topic, balls, 6, "six");
            case TOP_BOUNDARIES:
                return topBoundaryPlayer(topic, balls, 4, "four");
            case SCORECARD:
                return scorecard(topic, balls, all);
            case MATCH_SUMMARY:
                return matchSummary(topic, balls, all);
            case LAST_OVER:
                return lastOver(topic, inInnings);
            case TOSS:
                return refuse(topic, "The toss result is not stored in this match's recorded data.");
            case PLAYER_OF_MATCH:
                return refuse(topic, "A player-of-the-match award is not recorded in this match's data.");
            case TOP_BATTER:
                return topBatter(topic, innings, inInnings);
            case PLAYER_RUNS:
                return playerRuns(topic, q.player(), balls);
            case BOWLER_WICKETS:
                return bowlerWickets(topic, q.player(), balls);
            case BOUNDARIES: {
                if (inInnings.isEmpty()) {
                    return notStarted(topic, innings);
                }
                long fours = inInnings.stream().filter(b -> b.getRuns() == 4).count();
                long sixes = inInnings.stream().filter(b -> b.getRuns() == 6).count();
                return ok(topic, "Innings " + innings + ": " + plural((int) fours, "four") + " and "
                        + plural((int) sixes, "six", "sixes") + ".");
            }
            case EXTRAS:
                return extras(topic, innings, inInnings);
            case LAST_BALL:
                return lastBall(topic, balls.get(balls.size() - 1));
            case LEADING:
                return leading(topic, all);
            default:
                return refuse(topic, CANT_FIND);
        }
    }

    private AskResponse runRateComparison(String topic, List<InningsScore> all, String teamA, String teamB) {
        if (all.isEmpty()) return refuse(topic, CANT_FIND);
        InningsScore first = all.stream().filter(s -> s.innings() == 1).findFirst().orElse(null);
        InningsScore second = all.stream().filter(s -> s.innings() == 2).findFirst().orElse(null);
        if (first == null) return refuse(topic, CANT_FIND);
        String a = teamA == null ? "Innings 1" : teamA;
        if (second == null) return ok(topic, a + " has a run rate of " + first.runRate() + " runs per over; innings 2 has not started.");
        String b = teamB == null ? "Innings 2" : teamB;
        if (first.runRate() > second.runRate()) return ok(topic, a + " has the better run rate: " + first.runRate()
                + " versus " + b + " at " + second.runRate() + " runs per over.");
        if (second.runRate() > first.runRate()) return ok(topic, b + " has the better run rate: " + second.runRate()
                + " versus " + a + " at " + first.runRate() + " runs per over.");
        return ok(topic, a + " and " + b + " have equal run rates of " + first.runRate() + " runs per over.");
    }

    private AskResponse requiredRunRate(String topic, List<Ball> balls, List<InningsScore> all, int maxOvers) {
        if (all.stream().noneMatch(s -> s.innings() == 2)) return refuse(topic, "Required run rate is available only after the chase begins.");
        int target = all.stream().filter(s -> s.innings() == 1).mapToInt(InningsScore::runs).findFirst().orElse(-1) + 1;
        InningsScore chase = all.stream().filter(s -> s.innings() == 2).findFirst().orElseThrow();
        int remainingBalls = Math.max(0, maxOvers * 6 - chase.legalBalls());
        if (remainingBalls == 0) return refuse(topic, "No overs remain, so required run rate cannot be calculated.");
        int needed = Math.max(0, target - chase.runs());
        return ok(topic, "Required run rate is " + String.format(java.util.Locale.ROOT, "%.2f", needed * 6.0 / remainingBalls)
                + " runs per over (" + needed + " runs needed from " + remainingBalls + " balls).");
    }

    private AskResponse oversRemaining(String topic, Optional<InningsScore> score, int innings, int maxOvers) {
        if (score.isEmpty()) return notStarted(topic, innings);
        int remaining = Math.max(0, maxOvers * 6 - score.get().legalBalls());
        return ok(topic, remaining + " legal balls remain (" + (remaining / 6) + "." + (remaining % 6) + " overs).");
    }

    private AskResponse highestTeamScore(String topic, List<InningsScore> all) {
        if (all.isEmpty()) return refuse(topic, CANT_FIND);
        int max = all.stream().mapToInt(InningsScore::runs).max().orElse(0);
        List<Integer> innings = all.stream().filter(s -> s.runs() == max).map(InningsScore::innings).toList();
        return ok(topic, "The highest recorded team innings score in this match is " + max + " runs (innings "
                + innings.stream().map(String::valueOf).reduce((a,b) -> a + " and " + b).orElse("") + ").");
    }

    private AskResponse topBowler(String topic, List<Ball> balls) {
        Map<String, Integer> wickets = new LinkedHashMap<>();
        balls.stream().filter(b -> b.isWicket() && !"run out".equalsIgnoreCase(b.getWicketType()))
                .forEach(b -> wickets.merge(b.getBowler(), 1, Integer::sum));
        if (wickets.isEmpty()) return ok(topic, "No bowler has taken a recorded wicket.");
        int max = wickets.values().stream().max(Integer::compareTo).orElse(0);
        List<String> names = wickets.entrySet().stream().filter(e -> e.getValue() == max).map(Map.Entry::getKey).toList();
        return ok(topic, String.join(" and ", names) + " have taken the most wickets with " + plural(max, "wicket") + ".");
    }

    private AskResponse topBoundaryPlayer(String topic, List<Ball> balls, int boundaryRuns, String label) {
        Map<String, Integer> totals = new LinkedHashMap<>();
        balls.stream().filter(b -> b.getRuns() == boundaryRuns).forEach(b -> totals.merge(b.getBatter(), 1, Integer::sum));
        if (totals.isEmpty()) return ok(topic, "No " + label + "s have been recorded.");
        int max = totals.values().stream().max(Integer::compareTo).orElse(0);
        List<String> names = totals.entrySet().stream().filter(e -> e.getValue() == max).map(Map.Entry::getKey).toList();
        return ok(topic, String.join(" and ", names) + " have hit the most " + label + "s with " + max + ".");
    }

    private AskResponse scorecard(String topic, List<Ball> balls, List<InningsScore> scores) {
        if (balls.isEmpty()) return refuse(topic, CANT_FIND);
        StringBuilder out = new StringBuilder("Scorecard: ");
        for (InningsScore s : scores) {
            out.append("innings ").append(s.innings()).append(" ").append(s.runs()).append("/").append(s.wickets())
                    .append(" in ").append(s.overs()).append(" overs; ");
        }
        out.append("batting figures: ");
        batterStats(balls).forEach((name, stats) -> out.append(name).append(" ").append(stats.runs).append("(")
                .append(stats.balls).append("), "));
        out.setLength(Math.max(0, out.length() - 2));
        out.append(". Bowling figures: ");
        bowlerStats(balls).forEach((name, stats) -> out.append(name).append(" ").append(stats.wickets).append("/")
                .append(stats.runs).append(", "));
        out.setLength(Math.max(0, out.length() - 2));
        out.append(".");
        return ok(topic, out.toString());
    }

    private AskResponse matchSummary(String topic, List<Ball> balls, List<InningsScore> scores) {
        if (balls.isEmpty()) return refuse(topic, CANT_FIND);
        InningsScore latest = scores.get(scores.size() - 1);
        Ball last = balls.get(balls.size() - 1);
        return ok(topic, "The match is in innings " + latest.innings() + ": " + latest.runs() + "/" + latest.wickets()
                + " after " + latest.overs() + " overs. The last recorded delivery was by " + last.getBowler()
                + " to " + last.getBatter() + ".");
    }

    private AskResponse lastOver(String topic, List<Ball> inInnings) {
        if (inInnings.isEmpty()) return refuse(topic, CANT_FIND);
        int over = inInnings.get(inInnings.size() - 1).getOver();
        List<Ball> last = inInnings.stream().filter(b -> b.getOver() == over).toList();
        if (last.isEmpty()) return refuse(topic, CANT_FIND);
        int runs = last.stream().mapToInt(Ball::totalRuns).sum();
        int wickets = (int) last.stream().filter(Ball::isWicket).count();
        return ok(topic, "Over " + (over + 1) + " produced " + runs + " runs and " + wickets
                + " wicket(s) across " + last.size() + " recorded delivery entries.");
    }

    private AskResponse currentBatters(String topic, int innings, List<Ball> inInnings) {
        if (inInnings.isEmpty()) return notStarted(topic, innings);
        Map<String, Integer> appearances = new LinkedHashMap<>();
        inInnings.forEach(b -> appearances.put(b.getBatter(), appearances.getOrDefault(b.getBatter(), 0) + 1));
        if (appearances.isEmpty()) return refuse(topic, CANT_FIND);
        List<String> latest = appearances.keySet().stream().toList();
        List<String> latestTwo = latest.reversed().stream().limit(2).toList();
        return ok(topic, "Crease state is not stored, so I cannot confirm who is currently batting. "
                + "The latest recorded batter(s) for innings " + innings + " are "
                + String.join(" and ", latestTwo.reversed()) + ".");
    }

    private AskResponse topBatter(String topic, int innings, List<Ball> inInnings) {
        if (inInnings.isEmpty()) {
            return notStarted(topic, innings);
        }
        Map<String, Integer> runs = new LinkedHashMap<>();
        inInnings.forEach(b -> runs.merge(b.getBatter(), b.getRuns(), Integer::sum));
        int max = runs.values().stream().max(Comparator.naturalOrder()).orElse(0);
        List<String> leaders = new ArrayList<>();
        runs.forEach((name, r) -> {
            if (r == max) {
                leaders.add(name);
            }
        });
        String who = String.join(" and ", leaders);
        return ok(topic, "In innings " + innings + ", " + who + (leaders.size() > 1 ? " lead" : " leads")
                + " with " + plural(max, "run") + (leaders.size() > 1 ? " each." : "."));
    }

    private AskResponse playerRuns(String topic, String player, List<Ball> balls) {
        int runs = 0;
        int faced = 0;
        for (Ball b : balls) {
            if (b.getBatter().equals(player)) {
                runs += b.getRuns();
                if (b.getExtraType() != ExtraType.WIDE) {
                    faced++;
                }
            }
        }
        return ok(topic, player + " has " + plural(runs, "run") + " off " + plural(faced, "ball") + ".");
    }

    private AskResponse bowlerWickets(String topic, String player, List<Ball> balls) {
        long wickets = balls.stream()
                .filter(b -> b.getBowler().equals(player) && b.isWicket() && !"run out".equals(b.getWicketType()))
                .count();
        return ok(topic, player + " has taken " + plural((int) wickets, "wicket") + " (run-outs not counted).");
    }

    private AskResponse extras(String topic, int innings, List<Ball> inInnings) {
        if (inInnings.isEmpty()) {
            return notStarted(topic, innings);
        }
        int total = inInnings.stream().mapToInt(Ball::getExtras).sum();
        long wides = inInnings.stream().filter(b -> b.getExtraType() == ExtraType.WIDE).count();
        long noBalls = inInnings.stream().filter(b -> b.getExtraType() == ExtraType.NO_BALL).count();
        return ok(topic, "Innings " + innings + ": " + plural(total, "extra run") + " (" + plural((int) wides, "wide")
                + ", " + plural((int) noBalls, "no-ball") + ").");
    }

    private AskResponse lastBall(String topic, Ball b) {
        String what;
        if (b.isWicket()) {
            what = "WICKET, " + b.getBatter() + " out (" + b.getWicketType() + ")";
        } else if (b.getExtraType() != ExtraType.NONE) {
            what = b.getExtraType().name().toLowerCase().replace('_', ' ') + ", " + plural(b.totalRuns(), "run");
        } else {
            what = plural(b.getRuns(), "run");
        }
        return ok(topic, "Last ball (" + b.getOver() + "." + b.getBallInOver() + ", innings " + b.getInnings() + "): "
                + b.getBowler() + " to " + b.getBatter() + ", " + what + ".");
    }

    private AskResponse leading(String topic, List<InningsScore> all) {
        if (all.size() < 2) {
            return refuse(topic, "Only one innings has been played, so there is nothing to compare yet.");
        }
        InningsScore first = all.get(0);
        InningsScore second = all.get(1);
        if (second.runs() > first.runs()) {
            return ok(topic, "Innings 2 (" + second.runs() + "/" + second.wickets() + ") has passed innings 1 ("
                    + first.runs() + "/" + first.wickets() + ") by " + plural(second.runs() - first.runs(), "run")
                    + ".");
        }
        if (second.runs() == first.runs()) {
            return ok(topic, "Scores are level at " + first.runs() + " runs.");
        }
        return ok(topic, "Innings 1 is ahead: " + first.runs() + "/" + first.wickets() + " against "
                + second.runs() + "/" + second.wickets() + " in innings 2, a gap of "
                + plural(first.runs() - second.runs(), "run") + ".");
    }

    private static AskResponse ok(String topic, String answer) {
        return new AskResponse(answer, true, topic);
    }

    private static AskResponse refuse(String topic, String answer) {
        return new AskResponse(answer, false, topic);
    }

    private static AskResponse notStarted(String topic, int innings) {
        return new AskResponse("Innings " + innings + " hasn't started yet.", true, topic);
    }

    private record PlayerStats(int runs, int balls, int fours, int sixes) { }

    private record BowlerStats(int runs, int balls, int wickets) { }

    private static Map<String, PlayerStats> batterStats(List<Ball> balls) {
        Map<String, PlayerStats> out = new LinkedHashMap<>();
        balls.forEach(b -> {
            PlayerStats s = out.getOrDefault(b.getBatter(), new PlayerStats(0,0,0,0));
            out.put(b.getBatter(), new PlayerStats(s.runs + b.getRuns(),
                    s.balls + (b.isLegal() ? 1 : 0), s.fours + (b.getRuns() == 4 ? 1 : 0),
                    s.sixes + (b.getRuns() == 6 ? 1 : 0)));
        });
        return out;
    }

    private static Map<String, BowlerStats> bowlerStats(List<Ball> balls) {
        Map<String, BowlerStats> out = new LinkedHashMap<>();
        balls.forEach(b -> {
            BowlerStats s = out.getOrDefault(b.getBowler(), new BowlerStats(0,0,0));
            out.put(b.getBowler(), new BowlerStats(s.runs + b.totalRuns(),
                    s.balls + (b.isLegal() ? 1 : 0), s.wickets + (b.isWicket() && !"run out".equalsIgnoreCase(b.getWicketType()) ? 1 : 0)));
        });
        return out;
    }

    private static String plural(int n, String noun) {
        return plural(n, noun, noun + "s");
    }

    private static String plural(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }
}
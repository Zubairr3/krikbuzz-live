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
        return compose(q, balls, null, null);
    }

    public AskResponse compose(Question q, List<Ball> balls, String teamA, String teamB) {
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

    private static String plural(int n, String noun) {
        return plural(n, noun, noun + "s");
    }

    private static String plural(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }
}
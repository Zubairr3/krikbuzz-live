package com.krikbuzz.live.ask.service;

import com.krikbuzz.live.ai.AiClient;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Works out WHAT a fan is asking, never the answer. Keyword rules decide first. If they can not, an AI
 * may pick one topic from the fixed list below; anything else it says is thrown away. Either way the
 * answer is later computed from stored balls by {@link AnswerComposer}, so the AI can not invent a number.
 */
@Component
public class QuestionClassifier {

    public enum Topic {
        SCORE, WICKETS, OVERS, RUN_RATE, TOP_BATTER, PLAYER_RUNS, BOWLER_WICKETS, BOUNDARIES, EXTRAS,
        LAST_BALL, LAST_OVER, LEADING, CURRENT_INNINGS, CURRENT_TEAM, CURRENT_BATTERS, CURRENT_BOWLER,
        TOP_BOWLER, TOP_SIXES, TOP_BOUNDARIES, SCORECARD, MATCH_SUMMARY, REQUIRED_RUN_RATE,
        OVERS_REMAINING, HIGHEST_TEAM_SCORE, RUN_RATE_COMPARISON, TOSS, PLAYER_OF_MATCH,
        /** Refusals: */
        FUTURE, UNKNOWN_PLAYER, UNSUPPORTED
    }

    /** {@code player} is a name exactly as stored in the balls; {@code innings} null means "latest". */
    public record Question(Topic topic, String player, Integer innings) {
    }

    private static final Pattern FUTURE = Pattern.compile(
            "\\b(will|going to|gonna|predict|prediction|chances?|probab\\w*|who wins|win the match|forecast|"
                    + "next over|next ball|tomorrow|tonight|expected to)\\b");
    private static final Pattern WICKET_WORDS = Pattern.compile("\\b(wickets?|took|taken|dismiss\\w*)\\b");
    private static final Pattern UNKNOWN_PLAYER = Pattern.compile(
            "\\b(?:did|has|have|does|by|is|was)\\s+([a-z]+(?:\\s+[a-z]+)?)\\s+"
                    + "(?:score|scored|make|made|hit|bat|batting|bowl|bowled|bowling|take|took|get|got|out)\\b");
    private static final Set<String> NOT_NAMES = Set.of("the", "they", "we", "it", "team", "anyone", "anybody",
            "someone", "everyone", "he", "she", "who", "that", "this", "there", "a", "an", "innings", "match",
            "batting team", "bowling team", "first innings", "second innings");

    private final AiClient ai;

    public QuestionClassifier(AiClient ai) {
        this.ai = ai;
    }

    public Question classify(String raw, List<String> batters, List<String> bowlers) {
        String q = raw.toLowerCase(Locale.ROOT).replaceAll("[?!.,]", " ").replaceAll("\\s+", " ").trim();
        Integer innings = inningsIn(q);

        if (FUTURE.matcher(q).find()) {
            return new Question(Topic.FUTURE, null, null);
        }
        Optional<String> bowler = find(q, bowlers);
        Optional<String> batter = find(q, batters);
        if (bowler.isPresent()) {
            return WICKET_WORDS.matcher(q).find()
                    ? new Question(Topic.BOWLER_WICKETS, bowler.get(), innings)
                    : new Question(Topic.UNSUPPORTED, null, null);
        }
        if (batter.isPresent() && WICKET_WORDS.matcher(q).find()) {
            return new Question(Topic.UNSUPPORTED, null, null);
        }
        if (batter.isPresent()) {
            return new Question(Topic.PLAYER_RUNS, batter.get(), innings);
        }
        Matcher m = UNKNOWN_PLAYER.matcher(q);
        if (m.find() && !NOT_NAMES.contains(m.group(1)) && !NOT_NAMES.contains(m.group(1).split(" ")[0])) {
            return new Question(Topic.UNKNOWN_PLAYER, null, null);
        }
        Optional<Topic> byRule = byKeyword(q);
        if (byRule.isPresent()) {
            return new Question(byRule.get(), null, innings);
        }
        return new Question(aiTopic(raw).orElse(Topic.UNSUPPORTED), null, innings);
    }

    private static Optional<Topic> byKeyword(String q) {
        if (has(q, "player of the match", "man of the match", "player of match")) return Optional.of(Topic.PLAYER_OF_MATCH);
        if (has(q, "who won the toss", "toss result", "won toss")) return Optional.of(Topic.TOSS);
        if (has(q, "match summary", "summary of the match", "summarise", "summarize")) return Optional.of(Topic.MATCH_SUMMARY);
        if (has(q, "full scorecard", "show the scorecard", "batting scorecard", "bowling scorecard",
                "scorecard")) return Optional.of(Topic.SCORECARD);
        if (has(q, "which team has the better run rate", "better run rate", "compare run rates", "run rates")) {
            return Optional.of(Topic.RUN_RATE_COMPARISON);
        }
        if (has(q, "required run rate", "required rr")) return Optional.of(Topic.REQUIRED_RUN_RATE);
        if (has(q, "overs remaining", "overs left", "how many overs are left")) return Optional.of(Topic.OVERS_REMAINING);
        if (has(q, "highest team score", "highest innings score", "highest score in this match")) {
            return Optional.of(Topic.HIGHEST_TEAM_SCORE);
        }
        if (has(q, "last over", "previous over", "what happened in the over")) return Optional.of(Topic.LAST_OVER);
        if (has(q, "who took the most wickets", "most wickets", "highest wicket taker",
                "leading wicket taker")) return Optional.of(Topic.TOP_BOWLER);
        if (has(q, "hit the most sixes", "most sixes", "maximums")) return Optional.of(Topic.TOP_SIXES);
        if (has(q, "most boundaries", "hit the most fours", "most fours", "four most")) {
            return Optional.of(Topic.TOP_BOUNDARIES);
        }
        if (has(q, "who is batting", "who are batting", "batters at the crease", "at the crease",
                "current batters", "on strike")) {
            return Optional.of(Topic.CURRENT_BATTERS);
        }
        if (has(q, "who is bowling", "current bowler", "bowling now", "bowler now")) {
            return Optional.of(Topic.CURRENT_BOWLER);
        }
        if (has(q, "batting team", "which team is batting", "who is batting for")) {
            return Optional.of(Topic.CURRENT_TEAM);
        }
        if (has(q, "current innings", "which innings", "innings now")) {
            return Optional.of(Topic.CURRENT_INNINGS);
        }
        if (has(q, "last ball", "latest ball", "previous ball", "last delivery", "what just happened")) {
            return Optional.of(Topic.LAST_BALL);
        }
        if (has(q, "top scorer", "top batter", "top batsman", "best batter", "best batsman", "highest scorer",
                "most runs", "who scored the most")) {
            return Optional.of(Topic.TOP_BATTER);
        }
        if (has(q, "run rate", "runrate", "rr ", "required rate")) {
            return Optional.of(Topic.RUN_RATE);
        }
        if (has(q, "overs", "how long", "balls bowled")) {
            return Optional.of(Topic.OVERS);
        }
        if (has(q, "wicket", "wickets", "fallen", "how many out", "dismissed")) {
            return Optional.of(Topic.WICKETS);
        }
        if (has(q, "boundar", " fours", " sixes", "how many four", "how many six")) {
            return Optional.of(Topic.BOUNDARIES);
        }
        if (has(q, "extra", "wides", " wide", "no ball", "no-ball", "noball", "byes", "leg bye")) {
            return Optional.of(Topic.EXTRAS);
        }
        if (has(q, "winning", "leading", "ahead", "behind", "who is winning", "who's winning", "chasing")) {
            return Optional.of(Topic.LEADING);
        }
        if (has(q, "score", "total", "how many runs", "runs so far", "runs are")) {
            return Optional.of(Topic.SCORE);
        }
        return Optional.empty();
    }

    private Optional<Topic> aiTopic(String question) {
        if (!ai.isConfigured()) {
            return Optional.empty();
        }
        String allowed = String.join(", ", Arrays.stream(Topic.values())
                .filter(t -> t != Topic.FUTURE && t != Topic.UNKNOWN_PLAYER && t != Topic.UNSUPPORTED
                        && t != Topic.PLAYER_RUNS && t != Topic.BOWLER_WICKETS)
                .map(Enum::name).toList());
        String instruction = "Classify the cricket question into exactly one of these labels: " + allowed
                + ", NONE. Reply with the label only. If it is not clearly about one of them, reply NONE.";
        try {
            return ai.complete(instruction, question).map(s -> s.trim().toUpperCase(Locale.ROOT))
                    .flatMap(label -> Arrays.stream(Topic.values()).filter(t -> t.name().equals(label))
                            .filter(t -> allowed.contains(t.name())).findFirst());
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    private static Optional<String> find(String q, List<String> names) {
        for (String name : names) {
            String lower = name.toLowerCase(Locale.ROOT);
            if (q.contains(lower)) {
                return Optional.of(name);
            }
        }
        // A unique surname or first name is enough ("how many did Nair score").
        String hit = null;
        for (String name : names) {
            for (String part : name.toLowerCase(Locale.ROOT).split("\\s+")) {
                if (part.length() >= 3 && Pattern.compile("\\b" + Pattern.quote(part) + "\\b").matcher(q).find()) {
                    if (hit != null && !hit.equals(name)) {
                        return Optional.empty(); // ambiguous
                    }
                    hit = name;
                }
            }
        }
        return Optional.ofNullable(hit);
    }

    private static Integer inningsIn(String q) {
        if (has(q, "first innings", "1st innings", "innings 1", "innings one", "first inning")) {
            return 1;
        }
        if (has(q, "second innings", "2nd innings", "innings 2", "innings two", "second inning")) {
            return 2;
        }
        return null;
    }

    private static boolean has(String q, String... needles) {
        String padded = " " + q + " ";
        for (String n : needles) {
            if (padded.contains(n)) {
                return true;
            }
        }
        return false;
    }
}
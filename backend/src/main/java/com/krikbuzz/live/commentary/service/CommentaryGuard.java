package com.krikbuzz.live.commentary.service;

import com.krikbuzz.live.commentary.dto.CommentaryDtos.Facts;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides whether an AI-written line may be shown. The line must be one short sentence that adds no
 * facts: every number must come from the ball data, no milestone words, and no capitalised word other
 * than the sentence start, the two player names and a few cricket words. When in doubt, reject; the
 * template line is shown instead.
 */
public final class CommentaryGuard {

    private static final int MAX_LENGTH = 200;
    private static final Pattern DIGITS = Pattern.compile("\\d+");
    private static final Pattern WORDS = Pattern.compile("[A-Za-z][A-Za-z'-]*");
    private static final Set<String> SPELLED_NUMBERS = Set.of("one", "two", "three", "four", "five", "six",
            "seven", "eight", "nine", "ten", "eleven", "twelve", "twenty", "thirty", "forty", "fifty",
            "hundred", "century");
    private static final Set<String> BANNED = Set.of("century", "fifty", "hundred", "maiden", "hat-trick",
            "hattrick", "record", "debut", "captain", "milestone", "career", "fastest", "hundreds");
    private static final Set<String> ALLOWED_CAPS = Set.of("four", "six", "wicket", "out", "lbw", "no", "wide");

    private CommentaryGuard() {
    }

    public static boolean accepts(String text, Facts f) {
        if (text == null || text.isBlank() || text.length() > MAX_LENGTH
                || text.contains("\n") || text.contains("\r")) {
            return false;
        }
        Set<String> allowedNumbers = allowedNumbers(f);
        Matcher d = DIGITS.matcher(text);
        while (d.find()) {
            if (!allowedNumbers.contains(d.group())) {
                return false;
            }
        }
        Set<String> names = nameTokens(f);
        Matcher w = WORDS.matcher(text);
        boolean first = true;
        while (w.find()) {
            String word = w.group();
            String lower = word.toLowerCase(Locale.ROOT);
            if (BANNED.contains(lower)) {
                return false;
            }
            if (SPELLED_NUMBERS.contains(lower) && !spelledAllowed(lower, allowedNumbers)) {
                return false;
            }
            boolean capitalised = Character.isUpperCase(word.charAt(0));
            if (capitalised && !first && !names.contains(lower) && !ALLOWED_CAPS.contains(lower)) {
                return false;
            }
            first = false;
        }
        return true;
    }

    private static Set<String> allowedNumbers(Facts f) {
        Set<String> n = new HashSet<>();
        for (int v : new int[] {f.runs(), f.extras(), f.totalRuns(), f.inningsRuns(), f.inningsWickets()}) {
            n.add(String.valueOf(v));
        }
        n.add(f.overLabel());
        n.add(f.inningsOvers());
        for (String label : new String[] {f.overLabel(), f.inningsOvers()}) {
            for (String part : label.split("\\.")) {
                n.add(part);
            }
        }
        return n;
    }

    private static boolean spelledAllowed(String word, Set<String> allowedNumbers) {
        String[] names = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten"};
        for (int i = 0; i < names.length; i++) {
            if (names[i].equals(word)) {
                return allowedNumbers.contains(String.valueOf(i));
            }
        }
        return false; // eleven, twenty, fifty, hundred... are never allowed
    }

    private static Set<String> nameTokens(Facts f) {
        Set<String> t = new HashSet<>();
        for (String name : new String[] {f.batter(), f.bowler()}) {
            for (String part : name.split("\\s+")) {
                t.add(part.toLowerCase(Locale.ROOT));
            }
        }
        return t;
    }
}
package com.krikbuzz.live.chat.service;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;

/**
 * Decides whether a chat message may be shown to everyone. This is the rule-based layer: fast, free,
 * deterministic, and it works with no API key. (An AI check for the cases rules cannot judge is added on
 * top of it later; the rules always run first.)
 *
 * <p>What it blocks: links, spam (one character or one word repeated), threats, and abusive language in
 * English and Hinglish. Abuse is matched on whole words, never on parts of words, so cricket words such
 * as "mishit", "assassin" or "chink in the armour" pass. Before matching, a message is cleaned up so the
 * usual tricks do not work: capitals, accents, "sh1t", "$hit", "fuuuuck", "f u c k", "f.u.c.k", "f*ck".
 *
 * <p>The reason in a refusal never repeats the offending word.
 */
@Service
public class ModerationService {

    public static final String REASON_ABUSE = "Message blocked: abusive language is not allowed in chat.";
    public static final String REASON_THREAT = "Message blocked: threats are not allowed in chat.";
    public static final String REASON_LINK = "Message blocked: links are not allowed in chat.";
    public static final String REASON_SPAM = "Message blocked: it looks like spam.";

    /** The outcome of a check. {@code reason} is only set when the message is refused. */
    public record Verdict(boolean allowed, String reason) {

        static final Verdict OK = new Verdict(true, null);

        static Verdict blocked(String reason) {
            return new Verdict(false, reason);
        }
    }

    // ---- rules ----

    /** Whole words that are never fine. Matched exactly, or with a common ending (-s, -ing, -y ...). */
    private static final Set<String> WORDS = new HashSet<>(List.of(
            "fuck", "shit", "bullshit", "bitch", "bastard", "cunt", "slut", "whore", "asshole", "dickhead",
            "motherfucker", "wanker", "twat", "pussy", "retard", "faggot", "nigger", "nigga", "rapist", "kys",
            // Hinglish
            "madarchod", "behenchod", "bhenchod", "bhosdike", "bhosdi", "bsdk", "chutiya", "chutiye",
            "gandu", "gaandu", "harami", "haramzada", "randi", "lund", "lauda"));

    private static final Set<String> ENDINGS = new HashSet<>(List.of(
            "s", "es", "ed", "ing", "er", "ers", "y", "ty", "head", "face"));

    /** Long, distinctive words that are also caught when someone runs a message together. */
    private static final List<String> SQUASHED = List.of(
            "motherfucker", "madarchod", "behenchod", "bhenchod", "bhosdike", "chutiya", "chutiye", "haramzada");

    /** Threats, matched on the cleaned-up words with a space on each side. */
    private static final List<String> THREATS = List.of(
            " kill yourself ", " kill urself ", " kill your self ", " i will kill you ", " i ll kill you ",
            " ill kill you ", " ll kill you ", " hope you die ", " rape you ");

    private static final Pattern LINK = Pattern.compile(
            "(https?://|www\\.|\\b[a-z0-9-]+\\.(?:com|net|org|in|io|xyz|ly|me|co|app|gg|tv|info|biz|ru|cn|site|online|bet)\\b)");

    private static final Pattern SAME_CHAR_RUN = Pattern.compile("(.)\\1{19,}");
    private static final Pattern SAME_WORD_RUN = Pattern.compile("(?i)\\b(\\S+)(?:\\s+\\1\\b){7,}");

    private static final Pattern GLUE = Pattern.compile("(?<=\\p{L})['\u2019.](?=\\p{L})");
    private static final Pattern SPLIT = Pattern.compile("[^\\p{L}\\p{N}@$*]+");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern LETTER_RUN = Pattern.compile("(\\p{L})\\1{2,}");

    public Verdict check(String text) {
        if (text == null || text.isBlank()) {
            return Verdict.blocked("Message is empty.");
        }
        if (LINK.matcher(text.toLowerCase(Locale.ROOT)).find()) {
            return Verdict.blocked(REASON_LINK);
        }
        if (SAME_CHAR_RUN.matcher(text).find() || SAME_WORD_RUN.matcher(text).find()) {
            return Verdict.blocked(REASON_SPAM);
        }

        List<String> words = words(text);
        String padded = " " + String.join(" ", words) + " ";
        for (String threat : THREATS) {
            if (padded.contains(threat)) {
                return Verdict.blocked(REASON_THREAT);
            }
        }
        for (String word : words) {
            if (isAbusive(word)) {
                return Verdict.blocked(REASON_ABUSE);
            }
        }
        String squashed = String.join("", words);
        for (String bad : SQUASHED) {
            if (squashed.contains(bad)) {
                return Verdict.blocked(REASON_ABUSE);
            }
        }
        return Verdict.OK;
    }

    // ---- cleaning ----

    /** Lower-case, accent-free words, with look-alike characters turned back into letters. */
    private static List<String> words(String text) {
        String base = Normalizer.normalize(text, Normalizer.Form.NFKD);
        base = MARKS.matcher(base).replaceAll("").toLowerCase(Locale.ROOT);
        base = GLUE.matcher(base).replaceAll(""); // don't -> dont, f.u.c.k -> fuck

        List<String> cleaned = new ArrayList<>();
        for (String token : SPLIT.split(base)) {
            if (token.isEmpty()) {
                continue;
            }
            // Numbers and scores such as "100*" are left alone; only tokens with letters are un-leeted.
            cleaned.add(hasLetter(token) ? LETTER_RUN.matcher(unLeet(token)).replaceAll("$1") : token);
        }

        // "f u c k": three or more single letters in a row are one word.
        List<String> words = new ArrayList<>();
        StringBuilder run = new StringBuilder();
        int runLength = 0;
        for (String token : cleaned) {
            if (token.length() == 1 && Character.isLetter(token.charAt(0))) {
                run.append(token);
                runLength++;
                continue;
            }
            flushRun(words, run, runLength);
            runLength = 0;
            words.add(token);
        }
        flushRun(words, run, runLength);
        return words;
    }

    private static void flushRun(List<String> words, StringBuilder run, int runLength) {
        if (runLength >= 3) {
            words.add(run.toString());
        } else {
            for (int i = 0; i < run.length(); i++) {
                words.add(String.valueOf(run.charAt(i)));
            }
        }
        run.setLength(0);
    }

    private static boolean hasLetter(String token) {
        for (int i = 0; i < token.length(); i++) {
            if (Character.isLetter(token.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    private static String unLeet(String token) {
        StringBuilder sb = new StringBuilder(token.length());
        for (char c : token.toCharArray()) {
            sb.append(switch (c) {
                case '0' -> 'o';
                case '1' -> 'i';
                case '3' -> 'e';
                case '4' -> 'a';
                case '5' -> 's';
                case '7' -> 't';
                case '@' -> 'a';
                case '$' -> 's';
                default -> c;
            });
        }
        return sb.toString();
    }

    // ---- matching ----

    private static boolean isAbusive(String word) {
        if (word.indexOf('*') >= 0) {
            return maskedMatch(word);
        }
        if (WORDS.contains(word)) {
            return true;
        }
        for (String bad : WORDS) {
            if (word.startsWith(bad) && ENDINGS.contains(word.substring(bad.length()))) {
                return true;
            }
        }
        return false;
    }

    /** "f*ck": every * stands for any one letter. Needs at least two real letters so "***" never matches. */
    private static boolean maskedMatch(String word) {
        int letters = 0;
        for (int i = 0; i < word.length(); i++) {
            if (Character.isLetter(word.charAt(i))) {
                letters++;
            }
        }
        if (letters < 2) {
            return false;
        }
        for (String bad : WORDS) {
            if (bad.length() != word.length()) {
                continue;
            }
            boolean same = true;
            for (int i = 0; i < bad.length() && same; i++) {
                char c = word.charAt(i);
                same = c == '*' || c == bad.charAt(i);
            }
            if (same) {
                return true;
            }
        }
        return false;
    }
}
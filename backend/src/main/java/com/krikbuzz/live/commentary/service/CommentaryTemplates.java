package com.krikbuzz.live.commentary.service;

import com.krikbuzz.live.commentary.dto.CommentaryDtos.Facts;

/** The always-available commentary line, built from the ball data alone. No AI, no randomness. */
public final class CommentaryTemplates {

    private CommentaryTemplates() {
    }

    public static String line(Facts f) {
        String who = f.bowler() + " to " + f.batter() + ", ";
        if (f.wicket()) {
            return "WICKET! " + f.batter() + " is out (" + f.wicketType() + ") off " + f.bowler() + ". "
                    + f.inningsRuns() + "/" + f.inningsWickets() + " after " + f.inningsOvers() + " overs.";
        }
        switch (f.extraType()) {
            case WIDE:
                return who + "wide, " + plural(f.extras(), "run") + " added.";
            case NO_BALL:
                return who + "no-ball" + (f.runs() > 0 ? ", " + plural(f.runs(), "run") + " off the bat" : "")
                        + ", " + plural(f.totalRuns(), "run") + " in all.";
            case BYE:
                return who + plural(f.extras(), "bye") + ".";
            case LEG_BYE:
                return who + plural(f.extras(), "leg bye") + ".";
            default:
                break;
        }
        if (f.runs() == 6) {
            return "SIX! " + f.batter() + " launches " + f.bowler() + " over the boundary.";
        }
        if (f.runs() == 4) {
            return "FOUR! " + f.batter() + " finds the gap off " + f.bowler() + ".";
        }
        if (f.runs() == 0) {
            return who + "no run.";
        }
        return who + plural(f.runs(), "run") + ".";
    }

    private static String plural(int n, String noun) {
        return n + " " + noun + (n == 1 ? "" : "s");
    }
}
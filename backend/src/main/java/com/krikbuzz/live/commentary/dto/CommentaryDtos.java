package com.krikbuzz.live.commentary.dto;

import com.krikbuzz.live.match.entity.ExtraType;

public final class CommentaryDtos {

    private CommentaryDtos() {
    }

    /** Everything commentary may talk about: one ball plus the innings score right after it. */
    public record Facts(String batter, String bowler, int runs, int extras, int totalRuns, ExtraType extraType,
                        boolean wicket, String wicketType, String overLabel, int inningsRuns,
                        int inningsWickets, String inningsOvers) {

        public boolean notable() {
            return wicket || (extraType == ExtraType.NONE && (runs == 4 || runs == 6));
        }
    }

    /** The frame data of a "commentary" event on /ws/events. {@code source} is "ai", "fallback", or "template". */
    public record CommentaryEvent(long seq, int round, int innings, String overLabel, String text, String source) {
    }
}
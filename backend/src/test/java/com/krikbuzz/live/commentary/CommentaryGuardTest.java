package com.krikbuzz.live.commentary;

import static org.assertj.core.api.Assertions.assertThat;

import com.krikbuzz.live.commentary.dto.CommentaryDtos.Facts;
import com.krikbuzz.live.commentary.service.CommentaryGuard;
import com.krikbuzz.live.match.entity.ExtraType;
import org.junit.jupiter.api.Test;

class CommentaryGuardTest {

    private static final Facts SIX = new Facts("Aarav Nair", "Zain Qureshi", 6, 0, 6, ExtraType.NONE, false,
            null, "2.3", 41, 1, "2.3");

    private static boolean ok(String text) {
        return CommentaryGuard.accepts(text, SIX);
    }

    @Test
    void acceptsAPlainGroundedLine() {
        assertThat(ok("Aarav Nair smashes it over long-on for SIX off Zain Qureshi.")).isTrue();
        assertThat(ok("Huge hit, 6 runs and the score moves to 41/1.")).isTrue();
    }

    @Test
    void rejectsBlankLongOrMultiline() {
        assertThat(ok(null)).isFalse();
        assertThat(ok("   ")).isFalse();
        assertThat(ok("a ".repeat(120))).isFalse();
        assertThat(ok("First line.\nSecond line.")).isFalse();
    }

    @Test
    void rejectsNumbersNotInTheFacts() {
        assertThat(ok("Aarav Nair hits SIX, his 50th of the season.")).isFalse();
        assertThat(ok("That takes the score to 99/1.")).isFalse();
    }

    @Test
    void rejectsSpelledOutNumbersNotInTheFacts() {
        assertThat(ok("Aarav Nair has now hit seven sixes.")).isFalse();
        assertThat(ok("Fifty up for Aarav Nair.")).isFalse();
    }

    @Test
    void rejectsInventedMilestonesAndStats() {
        assertThat(ok("A record hit by Aarav Nair.")).isFalse();
        assertThat(ok("That is a maiden six for Aarav Nair.")).isFalse();
        assertThat(ok("Century for Aarav Nair!")).isFalse();
        assertThat(ok("The captain would be pleased.")).isFalse();
    }

    @Test
    void rejectsInventedNames() {
        assertThat(ok("Aarav Nair hits Virat for SIX.")).isFalse();
        assertThat(ok("Aarav Nair hits SIX into Mumbai.")).isFalse();
    }

    @Test
    void acceptsNameTokensAndWicketWords() {
        Facts w = new Facts("Aarav Nair", "Zain Qureshi", 0, 0, 0, ExtraType.NONE, true, "lbw", "3.1", 30, 2,
                "3.1");
        assertThat(CommentaryGuard.accepts("OUT! Zain Qureshi traps Nair LBW, 30/2.", w)).isTrue();
    }
}
package com.krikbuzz.live.commentary;

import static org.assertj.core.api.Assertions.assertThat;

import com.krikbuzz.live.commentary.dto.CommentaryDtos.Facts;
import com.krikbuzz.live.commentary.service.CommentaryGuard;
import com.krikbuzz.live.commentary.service.CommentaryTemplates;
import com.krikbuzz.live.match.entity.ExtraType;
import org.junit.jupiter.api.Test;

class CommentaryTemplatesTest {

    private static Facts f(int runs, int extras, ExtraType type, boolean wicket, String wicketType) {
        return new Facts("Aarav Nair", "Zain Qureshi", runs, extras, runs + extras, type, wicket, wicketType,
                "2.3", 21, 1, "2.3");
    }

    @Test
    void dotBall() {
        assertThat(CommentaryTemplates.line(f(0, 0, ExtraType.NONE, false, null)))
                .isEqualTo("Zain Qureshi to Aarav Nair, no run.");
    }

    @Test
    void singleRunIsSingular() {
        assertThat(CommentaryTemplates.line(f(1, 0, ExtraType.NONE, false, null))).contains("1 run.");
    }

    @Test
    void multipleRunsArePlural() {
        assertThat(CommentaryTemplates.line(f(3, 0, ExtraType.NONE, false, null))).contains("3 runs.");
    }

    @Test
    void fourAndSix() {
        assertThat(CommentaryTemplates.line(f(4, 0, ExtraType.NONE, false, null))).startsWith("FOUR!");
        assertThat(CommentaryTemplates.line(f(6, 0, ExtraType.NONE, false, null))).startsWith("SIX!");
    }

    @Test
    void wicketMentionsTypeAndScore() {
        assertThat(CommentaryTemplates.line(f(0, 0, ExtraType.NONE, true, "bowled")))
                .isEqualTo("WICKET! Aarav Nair is out (bowled) off Zain Qureshi. 21/1 after 2.3 overs.");
    }

    @Test
    void extras() {
        assertThat(CommentaryTemplates.line(f(0, 1, ExtraType.WIDE, false, null))).contains("wide, 1 run added");
        assertThat(CommentaryTemplates.line(f(2, 1, ExtraType.NO_BALL, false, null)))
                .contains("no-ball").contains("2 runs off the bat").contains("3 runs in all");
        assertThat(CommentaryTemplates.line(f(0, 2, ExtraType.BYE, false, null))).contains("2 byes");
        assertThat(CommentaryTemplates.line(f(0, 1, ExtraType.LEG_BYE, false, null))).contains("1 leg bye.");
    }

    @Test
    void everyTemplateLinePassesTheGuard() {
        for (ExtraType type : ExtraType.values()) {
            for (int runs = 0; runs <= 6; runs++) {
                Facts facts = f(runs, type == ExtraType.NONE ? 0 : 1, type, false, null);
                assertThat(CommentaryGuard.accepts(CommentaryTemplates.line(facts), facts))
                        .as(type + " " + runs).isTrue();
            }
        }
    }
}
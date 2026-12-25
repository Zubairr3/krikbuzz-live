package com.krikbuzz.live.chat.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

/** The rule-based moderation on its own: no Spring, no database. */
class ModerationServiceTest {

    private final ModerationService moderation = new ModerationService();

    @ParameterizedTest
    @ValueSource(strings = {
            "What a shot! Kohli is class",
            "Brilliant mishit but it still went for six",
            "That assassin of a yorker!",
            "Chink in the armour for India",
            "SIXXXXXXX!!!",
            "Kohli 100* \uD83D\uDD25",
            "6 6 6 6 6 6!",
            "2 4 6 W 1 0",
            "Bumrah to Smith, no run",
            "bitcoin is not cricket",
            "shiitake mushrooms",
            "Dhoni's finishing is unreal :)",
            "Pass the ball, the umpire is watching",
            "Scunthorpe is a town in England"})
    void ordinaryCricketTalkIsAllowed(String text) {
        assertThat(moderation.check(text).allowed()).as(text).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "you are a bastard",
            "FUCK this team",
            "F U C K this team",
            "f.u.c.k",
            "fuuuuuck",
            "sh1t over",
            "what a $hit umpire",
            "f*ck",
            "sh*t",
            "Sh\u00edt",
            "you fucking idiot",
            "This is bullshit",
            "BSDK",
            "madarchod umpire",
            "tum chutiye ho",
            "Bitch please"})
    void abusiveLanguageIsBlockedWhateverTheDisguise(String text) {
        ModerationService.Verdict verdict = moderation.check(text);
        assertThat(verdict.allowed()).as(text).isFalse();
        assertThat(verdict.reason()).isEqualTo(ModerationService.REASON_ABUSE);
    }

    @ParameterizedTest
    @ValueSource(strings = {"kill yourself", "I'll kill you", "i hope you die"})
    void threatsAreBlocked(String text) {
        ModerationService.Verdict verdict = moderation.check(text);
        assertThat(verdict.allowed()).as(text).isFalse();
        assertThat(verdict.reason()).isEqualTo(ModerationService.REASON_THREAT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"visit www.cheapbets.com now", "http://example.org", "https://x.io/win", "free runs at bets.xyz"})
    void linksAreBlocked(String text) {
        ModerationService.Verdict verdict = moderation.check(text);
        assertThat(verdict.allowed()).as(text).isFalse();
        assertThat(verdict.reason()).isEqualTo(ModerationService.REASON_LINK);
    }

    @Test
    void spamIsBlocked() {
        assertThat(moderation.check("a".repeat(25)).reason()).isEqualTo(ModerationService.REASON_SPAM);
        assertThat(moderation.check("buy buy buy buy buy buy buy buy").reason())
                .isEqualTo(ModerationService.REASON_SPAM);
        assertThat(moderation.check("go go go").allowed()).isTrue();
    }

    @Test
    void theReasonNeverRepeatsTheOffendingWord() {
        String reason = moderation.check("you bastard").reason();
        assertThat(reason).doesNotContainIgnoringCase("bastard");
    }

    @Test
    void emptyTextIsNotAllowed() {
        assertThat(moderation.check("   ").allowed()).isFalse();
        assertThat(moderation.check(null).allowed()).isFalse();
    }
}
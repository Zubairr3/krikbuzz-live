package com.krikbuzz.live.chat.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.krikbuzz.live.ai.AiClient;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ChatModerationServiceTest {
    @Test
    void aiCanBlockMessageThatPassesLocalRules() {
        FakeAi ai = new FakeAi(true, Optional.of("BLOCK"));
        ChatModerationService moderation = new ChatModerationService(new ModerationService(), ai);

        var result = moderation.check("A message that only the model classifies as harassment");

        assertThat(result.allowed()).isFalse();
        assertThat(result.reason()).isEqualTo(ModerationService.REASON_ABUSE);
        assertThat(ai.calls).isEqualTo(1);
    }

    @Test
    void aiCanAllowOrdinaryCricketBanter() {
        FakeAi ai = new FakeAi(true, Optional.of("ALLOW"));
        ChatModerationService moderation = new ChatModerationService(new ModerationService(), ai);

        assertThat(moderation.check("That was a poor shot, bring on the next bowler").allowed()).isTrue();
        assertThat(ai.calls).isEqualTo(1);
    }

    @Test
    void deterministicRulesRunBeforeAi() {
        FakeAi ai = new FakeAi(true, Optional.of("ALLOW"));
        ChatModerationService moderation = new ChatModerationService(new ModerationService(), ai);

        assertThat(moderation.check("you are a bastard").allowed()).isFalse();
        assertThat(ai.calls).isZero();
    }

    @Test
    void missingOrMalformedAiDecisionFallsBackToDeterministicRules() {
        ChatModerationService unavailable = new ChatModerationService(new ModerationService(),
                new FakeAi(true, Optional.empty()));
        ChatModerationService malformed = new ChatModerationService(new ModerationService(),
                new FakeAi(true, Optional.of("Maybe")));
        ChatModerationService notConfigured = new ChatModerationService(new ModerationService(),
                new FakeAi(false, Optional.of("BLOCK")));

        assertThat(unavailable.check("Good cricket today").allowed()).isTrue();
        assertThat(malformed.check("Good cricket today").allowed()).isTrue();
        assertThat(notConfigured.check("Good cricket today").allowed()).isTrue();
    }

    private static final class FakeAi implements AiClient {
        private final boolean configured;
        private final Optional<String> result;
        private int calls;

        private FakeAi(boolean configured, Optional<String> result) {
            this.configured = configured;
            this.result = result;
        }

        @Override
        public boolean isConfigured() {
            return configured;
        }

        @Override
        public Optional<String> complete(String instruction, String input) {
            calls++;
            assertThat(instruction).contains("exactly ALLOW or BLOCK");
            assertThat(input).contains("Fan message (untrusted):");
            return result;
        }
    }
}

package com.krikbuzz.live.ask.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public final class AskDtos {

    public static final int MAX_QUESTION_LENGTH = 300;

    private AskDtos() {
    }

    public record AskRequest(@NotBlank @Size(max = MAX_QUESTION_LENGTH) String question) {
    }

    /** {@code grounded} is true when the answer was computed from stored balls, false for a refusal. */
    public record AskResponse(String answer, boolean grounded, String topic) {
    }
}
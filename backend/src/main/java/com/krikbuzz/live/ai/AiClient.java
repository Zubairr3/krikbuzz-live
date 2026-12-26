package com.krikbuzz.live.ai;

import java.util.Optional;

/**
 * The one door to an AI provider. Everything else in the app talks to this interface, so the provider
 * can be swapped (or faked in tests) without touching commentary, Ask Match or the summary.
 *
 * <p>Contract: {@link #complete} never throws and never blocks longer than the configured timeout.
 * An empty result means "no AI text available", and callers must always have a non-AI fallback.
 */
public interface AiClient {

    /** True when a provider key is configured. Without a key the app still works, using templates. */
    boolean isConfigured();

    /**
     * @param instruction what the model must do (fixed text written by us, never user text)
     * @param input       the facts to work from
     * @return the model's text, or empty if the call failed, timed out, was over budget or is not configured
     */
    Optional<String> complete(String instruction, String input);
}
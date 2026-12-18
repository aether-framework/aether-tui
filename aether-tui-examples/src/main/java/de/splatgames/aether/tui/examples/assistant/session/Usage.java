package de.splatgames.aether.tui.examples.assistant.session;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

/**
 * Token counts of a session.
 *
 * <p>Tokens are estimated as one token per four characters, which is close enough for a status line
 * and needs no tokenizer.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>An immutable value.</p>
 *
 * @param inputTokens  the tokens sent to the model; zero or positive
 * @param outputTokens the tokens the model produced; zero or positive
 * @author Erik Pförtner
 * @since 0.1.0
 */
public record Usage(@Range(from = 0, to = Long.MAX_VALUE) long inputTokens,
                    @Range(from = 0, to = Long.MAX_VALUE) long outputTokens) {

    /** No tokens used. */
    @NotNull
    public static final Usage NONE = new Usage(0, 0);

    /**
     * Creates a usage and checks that both counts are not negative.
     *
     * @param inputTokens  the tokens sent to the model
     * @param outputTokens the tokens the model produced
     * @throws IllegalArgumentException if a count is negative
     */
    public Usage {
        if (inputTokens < 0 || outputTokens < 0) {
            throw new IllegalArgumentException("token counts must not be negative: " + inputTokens + ", "
                    + outputTokens);
        }
    }

    /**
     * Estimates the tokens of a text.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Usage.estimate("hello world!");   // 3
     * }</pre>
     *
     * @param text the text; must not be {@code null}
     * @return the estimated token count, rounded up; zero for an empty text
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public static int estimate(@NotNull final String text) {
        return (text.length() + 3) / 4;
    }

    /**
     * Returns this usage with more input tokens.
     *
     * @param tokens the tokens to add; zero or positive
     * @return a new usage; never {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public Usage plusInput(@Range(from = 0, to = Long.MAX_VALUE) final long tokens) {
        return new Usage(this.inputTokens + tokens, this.outputTokens);
    }

    /**
     * Returns this usage with more output tokens.
     *
     * @param tokens the tokens to add; zero or positive
     * @return a new usage; never {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public Usage plusOutput(@Range(from = 0, to = Long.MAX_VALUE) final long tokens) {
        return new Usage(this.inputTokens, this.outputTokens + tokens);
    }

    /**
     * Returns the total of input and output tokens.
     *
     * @return the sum; zero or positive
     */
    @Contract(pure = true)
    @Range(from = 0, to = Long.MAX_VALUE)
    public long total() {
        return this.inputTokens + this.outputTokens;
    }
}

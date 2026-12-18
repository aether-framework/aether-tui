package de.splatgames.aether.tui.examples.assistant.session;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.util.Locale;
import java.util.Optional;

/**
 * The simulated models the assistant can answer with.
 *
 * <p>No model is contacted: the answers are scripted. A model only changes how the scripted answer
 * is presented - how fast it streams and how long it "thinks" - and what the usage costs, so that
 * switching models with {@code /model} has a visible effect.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>An enum; immutable and safe to share.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public enum Model {

    /** The most thorough model: thinks longest, streams slowest, costs most. */
    LARGE("Aether Large", "Most capable for complex work", 6, 3_000, 15.0, 75.0),

    /** The default model: a balance of speed and depth. */
    MEDIUM("Aether Medium", "Smart, efficient model for everyday use", 9, 1_600, 3.0, 15.0),

    /** The fastest model: short thinking, fast streaming, cheapest. */
    SMALL("Aether Small", "Fastest model for quick answers", 14, 600, 0.8, 4.0);

    /** The name shown in the status line and the model picker. */
    @NotNull
    private final String displayName;

    /** The one-line description shown in the model picker. */
    @NotNull
    private final String description;

    /** How many characters one streaming tick reveals. */
    private final int charactersPerTick;

    /** How long a thinking step lasts, in milliseconds. */
    private final int thinkingMillis;

    /** The simulated price of one million input tokens, in US dollars. */
    private final double inputPricePerMillion;

    /** The simulated price of one million output tokens, in US dollars. */
    private final double outputPricePerMillion;

    /**
     * Creates a model constant.
     *
     * @param displayName           the name shown to the user
     * @param description           the one-line description
     * @param charactersPerTick     the characters one streaming tick reveals
     * @param thinkingMillis        the length of a thinking step in milliseconds
     * @param inputPricePerMillion  the price of a million input tokens
     * @param outputPricePerMillion the price of a million output tokens
     */
    Model(@NotNull final String displayName, @NotNull final String description, final int charactersPerTick,
          final int thinkingMillis, final double inputPricePerMillion, final double outputPricePerMillion) {
        this.displayName = displayName;
        this.description = description;
        this.charactersPerTick = charactersPerTick;
        this.thinkingMillis = thinkingMillis;
        this.inputPricePerMillion = inputPricePerMillion;
        this.outputPricePerMillion = outputPricePerMillion;
    }

    /**
     * Returns the model whose short name matches, ignoring case.
     *
     * <p>The short name is the constant name in lower case: {@code large}, {@code medium},
     * {@code small}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Model.byShortName("Small");   // Optional[SMALL]
     * }</pre>
     *
     * @param shortName the name typed by the user; must not be {@code null}
     * @return the matching model, or empty if there is none; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public static Optional<Model> byShortName(@NotNull final String shortName) {
        for (final Model model : values()) {
            if (model.shortName().equalsIgnoreCase(shortName)) {
                return Optional.of(model);
            }
        }
        return Optional.empty();
    }

    /**
     * Returns the short name used by {@code /model}.
     *
     * @return the constant name in lower case; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public String shortName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /**
     * Returns the name shown to the user.
     *
     * @return the display name; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public String displayName() {
        return this.displayName;
    }

    /**
     * Returns the one-line description shown in the model picker.
     *
     * @return the description; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public String description() {
        return this.description;
    }

    /**
     * Returns how many characters one streaming tick reveals.
     *
     * @return a positive character count
     */
    @Contract(pure = true)
    @Range(from = 1, to = Integer.MAX_VALUE)
    public int charactersPerTick() {
        return this.charactersPerTick;
    }

    /**
     * Returns how long a thinking step lasts.
     *
     * @return the duration in milliseconds; positive
     */
    @Contract(pure = true)
    @Range(from = 1, to = Integer.MAX_VALUE)
    public int thinkingMillis() {
        return this.thinkingMillis;
    }

    /**
     * Returns the simulated price of input tokens.
     *
     * @return US dollars per million input tokens; positive
     */
    @Contract(pure = true)
    public double inputPricePerMillion() {
        return this.inputPricePerMillion;
    }

    /**
     * Returns the simulated price of output tokens.
     *
     * @return US dollars per million output tokens; positive
     */
    @Contract(pure = true)
    public double outputPricePerMillion() {
        return this.outputPricePerMillion;
    }

    /**
     * Returns the simulated cost of a token usage with this model.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Model.MEDIUM.cost(new Usage(1_000_000, 0));   // 3.0
     * }</pre>
     *
     * @param usage the tokens used; must not be {@code null}
     * @return the cost in US dollars; zero or positive
     */
    @Contract(pure = true)
    public double cost(@NotNull final Usage usage) {
        return usage.inputTokens() / 1_000_000.0 * this.inputPricePerMillion
                + usage.outputTokens() / 1_000_000.0 * this.outputPricePerMillion;
    }
}

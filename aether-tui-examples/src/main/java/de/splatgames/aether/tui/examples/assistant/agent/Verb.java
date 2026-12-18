package de.splatgames.aether.tui.examples.assistant.agent;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Objects;
import java.util.random.RandomGenerator;

/**
 * The playful verb of one run: shown while the assistant works and, in the past tense, once it is
 * done.
 *
 * <p>Every run picks one at random, so the status line reads {@code Frolicking…} and the
 * transcript later records {@code Frolicked for 12s}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>An immutable record; safe to share.</p>
 *
 * @param present the verb while the run is in progress, such as {@code Frolicking}; never
 *                {@code null}
 * @param past    the verb once the run is over, such as {@code Frolicked}; never {@code null}
 * @author Erik Pförtner
 * @since 0.1.0
 */
public record Verb(@NotNull String present, @NotNull String past) {

    /** Every verb a run can pick. */
    @NotNull
    @Unmodifiable
    public static final List<Verb> ALL = List.of(
            new Verb("Frolicking", "Frolicked"),
            new Verb("Cogitating", "Cogitated"),
            new Verb("Pondering", "Pondered"),
            new Verb("Brewing", "Brewed"),
            new Verb("Churning", "Churned"),
            new Verb("Noodling", "Noodled"),
            new Verb("Percolating", "Percolated"),
            new Verb("Moseying", "Moseyed"),
            new Verb("Simmering", "Simmered"),
            new Verb("Crunching", "Crunched"));

    /**
     * Validates the components.
     *
     * @param present the verb while the run is in progress
     * @param past    the verb once the run is over
     * @throws NullPointerException if a component is {@code null}
     */
    public Verb {
        Objects.requireNonNull(present, "present");
        Objects.requireNonNull(past, "past");
    }

    /**
     * Picks a verb at random.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Verb verb = Verb.pick(RandomGenerator.getDefault());
     * }</pre>
     *
     * @param random the source of randomness; must not be {@code null}
     * @return one of {@link #ALL}; never {@code null}
     * @throws NullPointerException if {@code random} is {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public static Verb pick(@NotNull final RandomGenerator random) {
        Objects.requireNonNull(random, "random");
        return ALL.get(random.nextInt(ALL.size()));
    }
}

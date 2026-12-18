package de.splatgames.aether.tui.examples.assistant.ui;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.time.Duration;
import java.util.Objects;

/**
 * Formats a duration the way the status line and the turn summary show it.
 *
 * <p>Whole seconds only, with the larger units added once they are reached: {@code 42s},
 * {@code 1m 5s}, {@code 1h 2m 3s}. Negative durations are shown as {@code 0s}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; safe to call from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class Elapsed {

    /**
     * Prevents instantiation: this class only holds the formatter.
     */
    private Elapsed() {
    }

    /**
     * Formats a duration.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Elapsed.format(Duration.ofSeconds(65)); // "1m 5s"
     * }</pre>
     *
     * @param duration the duration; must not be {@code null}
     * @return the formatted duration; never {@code null}
     * @throws NullPointerException if {@code duration} is {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public static String format(@NotNull final Duration duration) {
        Objects.requireNonNull(duration, "duration");
        final long total = Math.max(0, duration.toSeconds());
        final long hours = total / 3_600;
        final long minutes = total % 3_600 / 60;
        final long seconds = total % 60;
        if (hours > 0) {
            return hours + "h " + minutes + "m " + seconds + "s";
        }
        return minutes > 0 ? minutes + "m " + seconds + "s" : seconds + "s";
    }
}

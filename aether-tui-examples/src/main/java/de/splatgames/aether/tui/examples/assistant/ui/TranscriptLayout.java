package de.splatgames.aether.tui.examples.assistant.ui;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Optional;

/**
 * The transcript laid out for one width: its lines, and where the user's prompts are among them.
 *
 * <p>The prompt positions let the conversation screen pin the prompt an answer belongs to at the
 * top while the answer is scrolled past it.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>An immutable record; the lists are unmodifiable copies.</p>
 *
 * @param lines   every line of the transcript, oldest first; never {@code null}
 * @param prompts the prompts in the order they appear; never {@code null}
 * @author Erik Pförtner
 * @since 0.1.0
 */
public record TranscriptLayout(@NotNull @Unmodifiable List<Line> lines, @NotNull @Unmodifiable List<Prompt> prompts) {

    /**
     * Validates the components and copies the lists.
     *
     * @param lines   every line of the transcript
     * @param prompts the prompts in the order they appear
     * @throws NullPointerException if a list or an element is {@code null}
     */
    public TranscriptLayout {
        lines = List.copyOf(lines);
        prompts = List.copyOf(prompts);
    }

    /**
     * Returns the prompt whose answer is shown from a line on, if that prompt starts above the line.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * layout.promptAbove(firstVisibleLine).ifPresent(prompt -> pin(prompt));
     * }</pre>
     *
     * @param line the index of the first visible line
     * @return the last prompt that starts before {@code line}, unless another prompt starts exactly
     *         at {@code line}; empty when there is none; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<Prompt> promptAbove(final int line) {
        Prompt found = null;
        for (final Prompt prompt : this.prompts) {
            if (prompt.first() > line) {
                break;
            }
            found = prompt;
        }
        return found == null || found.first() == line ? Optional.empty() : Optional.of(found);
    }

    /**
     * Where one prompt is among the lines.
     *
     * @param first  the index of its first line
     * @param height how many lines it takes, at least one
     */
    public record Prompt(@Range(from = 0, to = Integer.MAX_VALUE) int first,
                         @Range(from = 1, to = Integer.MAX_VALUE) int height) {

        /**
         * Validates the components.
         *
         * @param first  the index of its first line
         * @param height how many lines it takes
         * @throws IllegalArgumentException if {@code first} is negative or {@code height} is not
         *                                  positive
         */
        public Prompt {
            if (first < 0 || height < 1) {
                throw new IllegalArgumentException("invalid prompt position: " + first + "+" + height);
            }
        }
    }
}

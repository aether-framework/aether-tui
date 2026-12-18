package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * One completion suggestion for the word under the cursor.
 *
 * <p>A candidate separates what is inserted from what is shown:</p>
 * <ul>
 *   <li>{@link #value()} - the word as the parser should read it, unquoted; quoting is added by
 *       {@link CompletionRequest#apply(Candidate)} when the value needs it;</li>
 *   <li>{@link #display()} - the text a menu shows, for example a name with decoration;</li>
 *   <li>{@link #description()} - an optional explanation shown next to it;</li>
 *   <li>{@link #complete()} - whether the word is finished, so that inserting it also inserts a
 *       separator; {@code false} suits a partial value such as a directory to descend into.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * CompletionProvider colors = request -> Stream.of("red", "green", "blue")
 *         .filter(color -> color.startsWith(request.word()))
 *         .map(color -> Candidate.of(color, "set the color to " + color))
 *         .toList();
 *
 * CompletionProvider directories = request -> listDirectories(request.word()).stream()
 *         .map(dir -> new Candidate(dir + "/", dir + "/", "", false))   // keep typing after the slash
 *         .toList();
 * }</pre>
 *
 * @param value       the unquoted text to insert; must not be {@code null}, may be empty
 * @param display     the text a menu shows; must not be {@code null}
 * @param description an explanation; must not be {@code null}, may be empty
 * @param complete    whether a separator follows the value after insertion
 * @author Erik Pförtner
 * @see CompletionProvider
 * @see CompletionRequest#apply(Candidate)
 * @since 0.1.0
 */
public record Candidate(@NotNull String value, @NotNull String display, @NotNull String description,
                        boolean complete) {

    /**
     * Validates the components.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Candidate partial = new Candidate("src/", "src/", "directory", false);
     * }</pre>
     *
     * @param value       the unquoted text to insert; must not be {@code null}
     * @param display     the text a menu shows; must not be {@code null}
     * @param description an explanation; must not be {@code null}
     * @param complete    whether a separator follows after insertion
     * @throws NullPointerException if a component is {@code null}; the message names it
     */
    public Candidate {
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(display, "display");
        Objects.requireNonNull(description, "description");
    }

    /**
     * Creates a complete candidate shown as its value, without description.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Candidate.of("config");   // ("config", "config", "", true)
     * }</pre>
     *
     * @param value the text to insert and show; must not be {@code null}
     * @return a new candidate; never {@code null}
     * @throws NullPointerException if {@code value} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public static Candidate of(@NotNull final String value) {
        return new Candidate(value, value, "", true);
    }

    /**
     * Creates a complete candidate shown as its value, with a description.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Candidate.of("--json", "machine-readable output");
     * }</pre>
     *
     * @param value       the text to insert and show; must not be {@code null}
     * @param description an explanation; must not be {@code null}
     * @return a new candidate; never {@code null}
     * @throws NullPointerException if {@code value} or {@code description} is {@code null}
     */
    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    public static Candidate of(@NotNull final String value, @NotNull final String description) {
        return new Candidate(value, value, description, true);
    }
}

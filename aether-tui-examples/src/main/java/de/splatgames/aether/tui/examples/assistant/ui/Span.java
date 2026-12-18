package de.splatgames.aether.tui.examples.assistant.ui;

import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.TextWidth;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.util.Objects;

/**
 * A run of text drawn in one style.
 *
 * <h2>Thread Safety</h2>
 * <p>An immutable value.</p>
 *
 * @param text  the text; contains no line breaks by convention; never {@code null}
 * @param style the style every character is drawn in; never {@code null}
 * @author Erik Pförtner
 * @since 0.1.0
 */
public record Span(@NotNull String text, @NotNull Style style) {

    /**
     * Creates a span.
     *
     * @param text  the text
     * @param style the style
     * @throws NullPointerException if {@code text} or {@code style} is {@code null}
     */
    public Span {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(style, "style");
    }

    /**
     * Returns the number of terminal columns the text occupies.
     *
     * @return the display width; zero for empty text
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int width() {
        return TextWidth.of(this.text);
    }
}

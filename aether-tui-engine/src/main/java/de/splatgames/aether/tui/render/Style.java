package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * The complete appearance of one screen cell: foreground color, background color and six
 * text attributes.
 *
 * <p>A {@code Style} is fully resolved. There is no "inherit" state: {@link Color#DEFAULT} means
 * the terminal's default color, and every attribute is either on or off. Composition of
 * partial styles (a theme, a widget's hover state, a selection highlight) happens before a cell
 * is written, typically by chaining the {@code with*} methods on a base style.</p>
 *
 * <h2>Components</h2>
 * <ul>
 *   <li>{@link #foreground()} / {@link #withForeground(Color)} - the glyph color.</li>
 *   <li>{@link #background()} / {@link #withBackground(Color)} - the cell color.</li>
 *   <li>{@link #bold()}, {@link #dim()}, {@link #italic()}, {@link #underline()},
 *       {@link #reverse()}, {@link #strikethrough()} and their withers - the SGR text
 *       attributes.</li>
 * </ul>
 *
 * <h2>Performance Notes</h2>
 * <p>Every wither allocates a new record. Styles are usually built once per frame per distinct
 * look and then shared by many cells, so this is not a per-cell cost.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable; freely shareable.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * Theme theme = Theme.dark();
 * Style body = theme.baseStyle();
 * Style title = body.withForeground(theme.accent()).withBold(true);
 * Style disabled = body.withDim(true);
 *
 * ScreenBuffer buffer = new ScreenBuffer(40, 2);
 * buffer.putString(0, 0, "Settings", title);
 * buffer.putString(0, 1, "(read-only)", disabled);
 * }</pre>
 *
 * @param foreground    the glyph color; must not be {@code null}
 * @param background    the cell color; must not be {@code null}
 * @param bold          whether the text is bold (increased intensity)
 * @param dim           whether the text is dim (decreased intensity)
 * @param italic        whether the text is italic
 * @param underline     whether the text is underlined
 * @param reverse       whether foreground and background are swapped by the terminal
 * @param strikethrough whether the text is crossed out
 * @author Erik Pförtner
 * @see Color
 * @see Theme#baseStyle()
 * @see Cell
 * @since 0.1.0
 */
public record Style(@NotNull Color foreground, @NotNull Color background, boolean bold, boolean dim, boolean italic,
                    boolean underline, boolean reverse, boolean strikethrough) {

    /**
     * Default colors and no attributes: what the terminal shows after an SGR reset.
     */
    @NotNull
    public static final Style DEFAULT =
            new Style(Color.DEFAULT, Color.DEFAULT, false, false, false, false, false, false);

    /**
     * Validates the colors.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Style warning = new Style(Color.indexed(11), Color.DEFAULT,
     *         true, false, false, false, false, false);
     * }</pre>
     *
     * @param foreground    the glyph color; must not be {@code null}
     * @param background    the cell color; must not be {@code null}
     * @param bold          whether the text is bold
     * @param dim           whether the text is dim
     * @param italic        whether the text is italic
     * @param underline     whether the text is underlined
     * @param reverse       whether foreground and background are swapped
     * @param strikethrough whether the text is crossed out
     * @throws NullPointerException if {@code foreground} or {@code background} is {@code null}
     */
    public Style {
        Objects.requireNonNull(foreground, "foreground");
        Objects.requireNonNull(background, "background");
    }

    /**
     * Returns a style with the given colors and no attributes.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Style inverted = Style.of(Color.hex(0x000000), Color.hex(0xFFFFFF));
     * }</pre>
     *
     * @param foreground the glyph color; must not be {@code null}
     * @param background the cell color; must not be {@code null}
     * @return a new style with every attribute off; never {@code null}
     * @throws NullPointerException if {@code foreground} or {@code background} is {@code null}
     */
    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    public static Style of(@NotNull final Color foreground, @NotNull final Color background) {
        return new Style(foreground, background, false, false, false, false, false, false);
    }

    /**
     * Returns a copy of this style with a different foreground color.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Style error = Style.DEFAULT.withForeground(Theme.dark().error());
     * }</pre>
     *
     * @param foreground the new glyph color; must not be {@code null}
     * @return a new style that differs from this one at most in its foreground; never
     *         {@code null}
     * @throws NullPointerException if {@code foreground} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public Style withForeground(@NotNull final Color foreground) {
        return new Style(foreground, this.background, this.bold, this.dim, this.italic, this.underline, this.reverse,
                this.strikethrough);
    }

    /**
     * Returns a copy of this style with a different background color.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Style selected = Style.DEFAULT.withBackground(Color.indexed(4));
     * }</pre>
     *
     * @param background the new cell color; must not be {@code null}
     * @return a new style that differs from this one at most in its background; never
     *         {@code null}
     * @throws NullPointerException if {@code background} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public Style withBackground(@NotNull final Color background) {
        return new Style(this.foreground, background, this.bold, this.dim, this.italic, this.underline, this.reverse,
                this.strikethrough);
    }

    /**
     * Returns a copy of this style with the bold attribute set or cleared.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Style heading = Style.DEFAULT.withBold(true);
     * }</pre>
     *
     * @param bold whether the text is bold
     * @return a new style that differs from this one at most in {@code bold}; never {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public Style withBold(final boolean bold) {
        return new Style(this.foreground, this.background, bold, this.dim, this.italic, this.underline, this.reverse,
                this.strikethrough);
    }

    /**
     * Returns a copy of this style with the dim attribute set or cleared.
     *
     * <p>Terminals turn bold and dim off with one shared code, which is why the encoder always
     * rebuilds a style from a full reset rather than switching single attributes off.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Style hint = Style.DEFAULT.withDim(true);
     * }</pre>
     *
     * @param dim whether the text is dim
     * @return a new style that differs from this one at most in {@code dim}; never {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public Style withDim(final boolean dim) {
        return new Style(this.foreground, this.background, this.bold, dim, this.italic, this.underline, this.reverse,
                this.strikethrough);
    }

    /**
     * Returns a copy of this style with the italic attribute set or cleared.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Style emphasis = Style.DEFAULT.withItalic(true);
     * }</pre>
     *
     * @param italic whether the text is italic
     * @return a new style that differs from this one at most in {@code italic}; never
     *         {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public Style withItalic(final boolean italic) {
        return new Style(this.foreground, this.background, this.bold, this.dim, italic, this.underline, this.reverse,
                this.strikethrough);
    }

    /**
     * Returns a copy of this style with the underline attribute set or cleared.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Style link = Style.DEFAULT.withUnderline(true).withForeground(Color.indexed(12));
     * }</pre>
     *
     * @param underline whether the text is underlined
     * @return a new style that differs from this one at most in {@code underline}; never
     *         {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public Style withUnderline(final boolean underline) {
        return new Style(this.foreground, this.background, this.bold, this.dim, this.italic, underline, this.reverse,
                this.strikethrough);
    }

    /**
     * Returns a copy of this style with the reverse-video attribute set or cleared.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Style cursorCell = Style.DEFAULT.withReverse(true);
     * }</pre>
     *
     * @param reverse whether the terminal swaps foreground and background
     * @return a new style that differs from this one at most in {@code reverse}; never
     *         {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public Style withReverse(final boolean reverse) {
        return new Style(this.foreground, this.background, this.bold, this.dim, this.italic, this.underline, reverse,
                this.strikethrough);
    }

    /**
     * Returns a copy of this style with the strikethrough attribute set or cleared.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Style done = Style.DEFAULT.withStrikethrough(true).withDim(true);
     * }</pre>
     *
     * @param strikethrough whether the text is crossed out
     * @return a new style that differs from this one at most in {@code strikethrough}; never
     *         {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public Style withStrikethrough(final boolean strikethrough) {
        return new Style(this.foreground, this.background, this.bold, this.dim, this.italic, this.underline,
                this.reverse, strikethrough);
    }
}

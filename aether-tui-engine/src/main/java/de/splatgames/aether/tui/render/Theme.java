package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.util.Objects;

/**
 * A small named palette that views draw with: background, foreground, an accent color and the
 * two status colors for errors and success.
 *
 * <p>A theme is a plain value. This module keeps no global "current theme": a view reads the
 * theme it is given and builds its {@link Style}s from it. Switching themes at runtime therefore
 * means rendering the next frame with the other theme. The screen cells whose colors changed
 * then differ from the previous frame and {@link Diff#between(Frame, Frame)} repaints exactly
 * those cells, so a theme switch is not a special case of the renderer.</p>
 *
 * <h2>Built-in Themes</h2>
 * <ul>
 *   <li>{@link #dark()} - light text on a near-black background.</li>
 *   <li>{@link #light()} - dark text on a near-white background.</li>
 * </ul>
 * <p>Custom themes are created with the canonical constructor.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable; freely shareable.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * Theme theme = userPrefersLight ? Theme.light() : Theme.dark();
 * ScreenBuffer buffer = new ScreenBuffer(40, 3);
 * buffer.fill(0, 0, 40, 3, new Cell(" ", theme.baseStyle()));
 * buffer.putString(1, 0, "Build", theme.baseStyle().withForeground(theme.accent()));
 * buffer.putString(1, 1, "passed", theme.baseStyle().withForeground(theme.success()));
 * }</pre>
 *
 * @param background the default cell color; must not be {@code null}
 * @param foreground the default text color; must not be {@code null}
 * @param accent     the color for highlights, titles and focus; must not be {@code null}
 * @param error      the color for errors; must not be {@code null}
 * @param success    the color for success messages; must not be {@code null}
 * @author Erik Pförtner
 * @see Style
 * @see Color
 * @since 0.1.0
 */
public record Theme(@NotNull Color background, @NotNull Color foreground, @NotNull Color accent,
                    @NotNull Color error, @NotNull Color success) {

    /**
     * Validates the components.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Theme mono = new Theme(Color.DEFAULT, Color.DEFAULT, Color.indexed(15),
     *         Color.indexed(1), Color.indexed(2));
     * }</pre>
     *
     * @param background the default cell color; must not be {@code null}
     * @param foreground the default text color; must not be {@code null}
     * @param accent     the highlight color; must not be {@code null}
     * @param error      the error color; must not be {@code null}
     * @param success    the success color; must not be {@code null}
     * @throws NullPointerException if any component is {@code null}; the message names it
     */
    public Theme {
        Objects.requireNonNull(background, "background");
        Objects.requireNonNull(foreground, "foreground");
        Objects.requireNonNull(accent, "accent");
        Objects.requireNonNull(error, "error");
        Objects.requireNonNull(success, "success");
    }

    /**
     * Returns the built-in dark theme.
     *
     * <p>Values: background {@code 0x1E1E1E}, foreground {@code 0xDCDCDC}, accent
     * {@code 0x61AFEF}, error {@code 0xE06C75}, success {@code 0x98C379}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Style body = Theme.dark().baseStyle();
     * }</pre>
     *
     * @return a theme with the values above; each call may return a new instance, equal by
     *         value
     */
    @Contract(value = "-> new", pure = true)
    @NotNull
    public static Theme dark() {
        return new Theme(Color.hex(0x1E1E1E), Color.hex(0xDCDCDC), Color.hex(0x61AFEF),
                Color.hex(0xE06C75), Color.hex(0x98C379));
    }

    /**
     * Returns the built-in light theme.
     *
     * <p>Values: background {@code 0xFAFAFA}, foreground {@code 0x383A42}, accent
     * {@code 0x4078F2}, error {@code 0xE45649}, success {@code 0x50A14F}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Style body = Theme.light().baseStyle();
     * }</pre>
     *
     * @return a theme with the values above; each call may return a new instance, equal by
     *         value
     */
    @Contract(value = "-> new", pure = true)
    @NotNull
    public static Theme light() {
        return new Theme(Color.hex(0xFAFAFA), Color.hex(0x383A42), Color.hex(0x4078F2),
                Color.hex(0xE45649), Color.hex(0x50A14F));
    }

    /**
     * Returns the style for ordinary text in this theme: the theme's foreground on its
     * background, without attributes.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Theme theme = Theme.dark();
     * Style title = theme.baseStyle().withForeground(theme.accent()).withBold(true);
     * }</pre>
     *
     * @return {@code Style.of(foreground(), background())}; never {@code null}
     */
    @Contract(value = "-> new", pure = true)
    @NotNull
    public Style baseStyle() {
        return Style.of(this.foreground, this.background);
    }
}

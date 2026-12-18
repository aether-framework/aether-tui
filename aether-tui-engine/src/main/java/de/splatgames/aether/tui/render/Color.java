package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.util.Objects;

/**
 * A terminal color: the terminal's own default, one of the 256 indexed palette entries, or a
 * 24-bit RGB value.
 *
 * <p>{@code Color} is a closed hierarchy of exactly three records. Code that turns a color into
 * output consumes it with an exhaustive {@code switch}, so a new kind of color would be a
 * compile error everywhere it matters rather than a silently ignored case. A color is a pure
 * value: two colors are equal exactly when they are of the same kind and have the same
 * components.</p>
 *
 * <h2>Color Kinds</h2>
 * <ul>
 *   <li>{@link Default} ({@link #DEFAULT}) - whatever the terminal uses when no color is set.
 *       It is not a concrete RGB value; a light and a dark terminal profile show it
 *       differently.</li>
 *   <li>{@link Indexed} ({@link #indexed(int)}) - palette entry {@code 0..255}. Entries
 *       {@code 0..15} are the classic and bright ANSI colors whose actual appearance the user's
 *       terminal theme decides; {@code 16..255} are the xterm color cube and gray ramp.</li>
 *   <li>{@link Rgb} ({@link #rgb(int, int, int)}, {@link #hex(int)}) - an exact 24-bit
 *       color.</li>
 * </ul>
 *
 * <h2>Transitions</h2>
 * <p>{@link #lerp(Color, Color, double)} interpolates between two colors for animated
 * transitions such as a hover highlight fading in. Only two {@link Rgb} colors can be blended;
 * any other pair switches hard at the end of the transition.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>All implementations are immutable records and every static method is pure; colors may be
 * shared freely between threads.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * Color accent = Color.hex(0x61AFEF);
 * Color warning = Color.indexed(11);
 * Style label = Style.DEFAULT.withForeground(accent).withBold(true);
 *
 * // Fade the label's background from the terminal default towards the accent color.
 * // Default and Rgb cannot be blended, so the background switches at t == 1.0.
 * for (double t = 0.0; t <= 1.0; t += 0.25) {
 *     Style frameStyle = label.withBackground(Color.lerp(Color.DEFAULT, accent, t));
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Style
 * @see Theme
 * @see AnsiWriter
 * @since 0.1.0
 */
public sealed interface Color permits Color.Default, Color.Indexed, Color.Rgb {

    /**
     * The terminal's default color.
     *
     * <p>Every {@link Default} instance is equal to this one; the constant exists so callers do
     * not allocate.</p>
     */
    @NotNull
    Color DEFAULT = new Default();

    /**
     * Returns the indexed palette color with the given index.
     *
     * <p>Indices {@code 0..7} are the standard ANSI colors, {@code 8..15} their bright
     * variants, {@code 16..231} the 6x6x6 color cube and {@code 232..255} the gray ramp.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Color red = Color.indexed(1);
     * Color brightRed = Color.indexed(9);
     * }</pre>
     *
     * @param index the palette index, {@code 0..255}
     * @return an {@link Indexed} color with that index; never {@code null}
     * @throws IllegalArgumentException if {@code index} is outside {@code 0..255}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static Color indexed(@Range(from = 0, to = 255) final int index) {
        return new Indexed(index);
    }

    /**
     * Returns the 24-bit color with the given components.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Color orange = Color.rgb(255, 165, 0);
     * }</pre>
     *
     * @param red   the red component, {@code 0..255}
     * @param green the green component, {@code 0..255}
     * @param blue  the blue component, {@code 0..255}
     * @return an {@link Rgb} color; never {@code null}
     * @throws IllegalArgumentException if any component is outside {@code 0..255}; the message
     *                                  names the offending component
     */
    @Contract(value = "_, _, _ -> new", pure = true)
    @NotNull
    static Color rgb(@Range(from = 0, to = 255) final int red, @Range(from = 0, to = 255) final int green,
                     @Range(from = 0, to = 255) final int blue) {
        return new Rgb(red, green, blue);
    }

    /**
     * Returns the 24-bit color packed as {@code 0xRRGGBB}.
     *
     * <p>This is the notation color pickers and style sheets use, so a palette can be copied
     * straight into code.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Color c = Color.hex(0x1E2F3A); // equals Color.rgb(0x1E, 0x2F, 0x3A)
     * }</pre>
     *
     * @param rgb the color as {@code 0xRRGGBB}; bits above the lowest 24 must be zero
     * @return an {@link Rgb} color; never {@code null}
     * @throws IllegalArgumentException if {@code rgb} has any bit above bit 23 set, which
     *                                  includes every negative value
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static Color hex(@Range(from = 0, to = 0xFFFFFF) final int rgb) {
        if ((rgb & ~0xFFFFFF) != 0) {
            throw new IllegalArgumentException(
                    "rgb must be in [0x000000, 0xFFFFFF]: 0x" + Integer.toHexString(rgb));
        }
        return new Rgb((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF);
    }

    /**
     * Interpolates between two colors.
     *
     * <p>If both colors are {@link Rgb}, each component is blended linearly and rounded half
     * up: {@code (int) Math.round(a + (b - a) * t)}. {@code t == 0.0} yields a color equal to
     * {@code from}, {@code t == 1.0} one equal to {@code to}.</p>
     *
     * <p>Any other combination (an {@link Indexed} or {@link Default} on either side) has no
     * meaningful blend, because the actual appearance of those colors is decided by the
     * terminal. Such a transition returns {@code from} for every {@code t < 1.0} and {@code to}
     * at exactly {@code t == 1.0}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Color gray = Color.lerp(Color.rgb(0, 0, 0), Color.rgb(255, 255, 255), 0.5);
     * // gray equals Color.rgb(128, 128, 128)
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Allocates at most one record; suitable for calling once per cell per animation
     * frame.</p>
     *
     * @param from the color at {@code t == 0.0}; must not be {@code null}
     * @param to   the color at {@code t == 1.0}; must not be {@code null}
     * @param t    the progress of the transition, {@code 0.0..1.0} inclusive
     * @return the interpolated color; never {@code null}
     * @throws NullPointerException     if {@code from} or {@code to} is {@code null}
     * @throws IllegalArgumentException if {@code t} is NaN, below {@code 0.0} or above
     *                                  {@code 1.0}
     */
    @Contract(pure = true)
    @NotNull
    static Color lerp(@NotNull final Color from, @NotNull final Color to, final double t) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        if (!(t >= 0.0 && t <= 1.0)) {
            throw new IllegalArgumentException("t must be in [0.0, 1.0]: " + t);
        }
        if (from instanceof Rgb(int r1, int g1, int b1) && to instanceof Rgb(int r2, int g2, int b2)) {
            return new Rgb(blend(r1, r2, t), blend(g1, g2, t), blend(b1, b2, t));
        }
        return t < 1.0 ? from : to;
    }

    /**
     * Blends one color component linearly and rounds the result half up.
     *
     * <p>Kept separate so that all three components of {@link #lerp(Color, Color, double)} are
     * guaranteed to use the identical formula, {@code (int) Math.round(a + (b - a) * t)}. Because
     * {@code t} is already validated to lie in {@code 0.0..1.0}, the result lies between {@code a}
     * and {@code b} and needs no further range check.</p>
     *
     * @param a the component value at {@code t == 0.0}, {@code 0..255}
     * @param b the component value at {@code t == 1.0}, {@code 0..255}
     * @param t the progress of the transition, {@code 0.0..1.0} inclusive
     * @return the blended component, between {@code a} and {@code b} inclusive
     */
    @Contract(pure = true)
    @Range(from = 0, to = 255)
    private static int blend(@Range(from = 0, to = 255) final int a,
                                                         @Range(from = 0, to = 255) final int b,
                                                         final double t) {
        return (int) Math.round(a + (b - a) * t);
    }

    /**
     * The terminal's default color (SGR 39 for the foreground, 49 for the background).
     *
     * <p>All instances are equal. Prefer {@link Color#DEFAULT}.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * boolean same = new Color.Default().equals(Color.DEFAULT); // true
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @author Erik Pförtner
     */
    record Default() implements Color {
    }

    /**
     * A color from the terminal's 256-entry palette.
     *
     * <h2>Example</h2>
     * <pre>{@code
     * Color.Indexed cyan = new Color.Indexed(6);
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @param index the palette index, {@code 0..255}
     * @author Erik Pförtner
     */
    record Indexed(@Range(from = 0, to = 255) int index) implements Color {

        /**
         * Validates the index.
         *
         * @param index the palette index, {@code 0..255}
         * @throws IllegalArgumentException if {@code index} is outside {@code 0..255}
         */
        public Indexed {
            if (index < 0 || index > 255) {
                throw new IllegalArgumentException("index must be in [0, 255]: " + index);
            }
        }
    }

    /**
     * An exact 24-bit color.
     *
     * <h2>Example</h2>
     * <pre>{@code
     * Color.Rgb teal = new Color.Rgb(0, 128, 128);
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @param red   the red component, {@code 0..255}
     * @param green the green component, {@code 0..255}
     * @param blue  the blue component, {@code 0..255}
     * @author Erik Pförtner
     */
    record Rgb(@Range(from = 0, to = 255) int red, @Range(from = 0, to = 255) int green,
               @Range(from = 0, to = 255) int blue) implements Color {

        /**
         * Validates the components.
         *
         * @param red   the red component, {@code 0..255}
         * @param green the green component, {@code 0..255}
         * @param blue  the blue component, {@code 0..255}
         * @throws IllegalArgumentException if any component is outside {@code 0..255}; the
         *                                  message names the offending component
         */
        public Rgb {
            checkComponent("red", red);
            checkComponent("green", green);
            checkComponent("blue", blue);
        }

        /**
         * Rejects a component value outside {@code 0..255}.
         *
         * <p>A helper rather than three inline checks so that the exception message always names
         * the offending component, which is what callers of {@link Color#rgb(int, int, int)}
         * need to find the bad argument.</p>
         *
         * @param name  the component name used in the exception message; must not be {@code null}
         * @param value the component value to check; any value
         * @throws IllegalArgumentException if {@code value} is outside {@code 0..255}; the message
         *                                  starts with {@code name}
         */
        private static void checkComponent(@NotNull final String name, final int value) {
            if (value < 0 || value > 255) {
                throw new IllegalArgumentException(name + " must be in [0, 255]: " + value);
            }
        }
    }
}

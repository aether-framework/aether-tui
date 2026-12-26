package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.util.Objects;

/**
 * One cell of the screen grid: a single user-perceived character and the {@link Style} it is
 * drawn with.
 *
 * <p>A cell is either a <em>head</em> or a <em>continuation</em>:</p>
 * <ul>
 *   <li>A head holds exactly one grapheme cluster in {@link #symbol()} - for example
 *       {@code "a"}, {@code "漢"}, an {@code e} followed by a combining accent, or a whole emoji
 *       family joined with zero-width joiners. Its {@link #width()} is {@code 1} or {@code 2}
 *       columns.</li>
 *   <li>A continuation has an empty symbol and width {@code 0}. It occupies the right-hand
 *       column of a width-2 head and carries that head's style. Grids create continuations
 *       themselves; {@link ScreenBuffer#set(int, int, Cell)} refuses them.</li>
 * </ul>
 *
 * <h2>Validation</h2>
 * <p>A non-empty symbol must be something a terminal can draw as one glyph. The constructor
 * rejects control characters (which include {@code ESC}, so no escape sequence can reach the
 * terminal through a cell), U+2028 LINE SEPARATOR and U+2029 PARAGRAPH SEPARATOR, unpaired
 * surrogates, more than {@link #MAX_SYMBOL_CODE_POINTS} code points, more than one grapheme
 * cluster, and clusters of width zero such as a lone combining mark. Text from untrusted sources
 * should be written with {@link ScreenBuffer#putString(int, int, String, Style)}, which replaces,
 * cuts or skips such input instead of throwing.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable; freely shareable.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * Style border = Style.DEFAULT.withForeground(Color.indexed(8));
 * ScreenBuffer buffer = new ScreenBuffer(10, 3);
 * buffer.set(0, 0, Cell.of(0x250C, border));        // top-left corner
 * buffer.fill(1, 0, 8, 1, Cell.of(0x2500, border)); // horizontal line
 * buffer.set(9, 0, Cell.of(0x2510, border));        // top-right corner
 * Cell corner = buffer.get(0, 0);                   // corner.width() == 1
 * }</pre>
 *
 * @param symbol the grapheme cluster, or the empty string for a continuation; must not be
 *               {@code null}
 * @param style  the appearance of the cell; must not be {@code null}
 * @author Erik Pförtner
 * @see ScreenBuffer
 * @see TextWidth
 * @since 0.1.0
 */
public record Cell(@NotNull String symbol, @NotNull Style style) {

    /**
     * A space in the default style: what the terminal shows after a reset and erase.
     */
    @NotNull
    public static final Cell BLANK = new Cell(" ", Style.DEFAULT);

    /**
     * The largest number of code points a symbol may have: {@value}.
     *
     * <p>Real characters stay far below it: an emoji family with skin tones or a flag of a
     * region has fewer than fifteen. The limit stops one grapheme cluster - a letter followed by
     * thousands of combining marks - from making a single cell, and every frame that writes it,
     * arbitrarily large. {@link ScreenBuffer#putString(int, int, String, Style)} and
     * {@link TextWidth} keep the first {@value} code points of a longer cluster and drop the
     * rest.</p>
     *
     * @since 0.1.1
     */
    public static final int MAX_SYMBOL_CODE_POINTS = 32;

    /**
     * Validates the symbol.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cell accented = new Cell("é", Style.DEFAULT); // one cluster, width 1
     * Cell wide = new Cell("漢", Style.DEFAULT);           // width 2
     * }</pre>
     *
     * @param symbol the grapheme cluster, or the empty string for a continuation; must not be
     *               {@code null}
     * @param style  the appearance of the cell; must not be {@code null}
     * @throws NullPointerException     if {@code symbol} or {@code style} is {@code null}
     * @throws IllegalArgumentException if a non-empty {@code symbol} contains a control
     *                                  character, U+2028, U+2029 or an unpaired surrogate, has
     *                                  more than {@link #MAX_SYMBOL_CODE_POINTS} code points, is
     *                                  not exactly one grapheme cluster, or has a display width of
     *                                  zero
     */
    public Cell {
        Objects.requireNonNull(symbol, "symbol");
        Objects.requireNonNull(style, "style");
        if (!symbol.isEmpty()) {
            validateSymbol(symbol);
        }
    }

    /**
     * Returns a head cell holding a single code point.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cell check = Cell.of(0x2714, Style.DEFAULT.withForeground(Theme.dark().success()));
     * }</pre>
     *
     * @param codePoint the code point to draw, {@code 0..0x10FFFF}
     * @param style     the appearance of the cell; must not be {@code null}
     * @return a new head cell; never {@code null}
     * @throws IllegalArgumentException if {@code codePoint} is not a valid code point, or is a
     *                                  code point the constructor rejects (control character,
     *                                  U+2028, U+2029, surrogate, zero width)
     * @throws NullPointerException     if {@code style} is {@code null}
     */
    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    public static Cell of(@Range(from = 0, to = 0x10FFFF) final int codePoint, @NotNull final Style style) {
        return new Cell(Character.toString(codePoint), style);
    }

    /**
     * Returns a continuation cell with the given style.
     *
     * <p>Continuations only occur in the right-hand column of a width-2 head inside a grid.
     * They are exposed so that code reading a {@link Frame} can recognize them; they cannot be
     * written with {@link ScreenBuffer#set(int, int, Cell)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer buffer = new ScreenBuffer(2, 1);
     * buffer.set(0, 0, new Cell("漢", Style.DEFAULT));
     * boolean same = buffer.get(1, 0).equals(Cell.continuation(Style.DEFAULT)); // true
     * }</pre>
     *
     * @param style the style of the width-2 head this cell continues; must not be {@code null}
     * @return a cell with an empty symbol; never {@code null}
     * @throws NullPointerException if {@code style} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public static Cell continuation(@NotNull final Style style) {
        return new Cell("", style);
    }

    /**
     * Returns whether this cell is the right-hand half of a width-2 head.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cell.BLANK.isContinuation();                          // false
     * Cell.continuation(Style.DEFAULT).isContinuation();    // true
     * }</pre>
     *
     * @return {@code true} exactly when {@link #symbol()} is empty
     */
    @Contract(pure = true)
    public boolean isContinuation() {
        return this.symbol.isEmpty();
    }

    /**
     * Returns the number of columns this cell's symbol occupies.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new Cell("a", Style.DEFAULT).width();   // 1
     * new Cell("漢", Style.DEFAULT).width();  // 2
     * Cell.continuation(Style.DEFAULT).width(); // 0
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Computed on each call from the symbol's code points; constant time for the usual one
     * or two code points.</p>
     *
     * @return {@code 0} for a continuation, otherwise {@code 1} or {@code 2}
     * @see TextWidth
     */
    @Contract(pure = true)
    @Range(from = 0, to = 2)
    public int width() {
        return this.symbol.isEmpty() ? 0 : TextWidth.clusterWidth(this.symbol);
    }

    /**
     * Returns a cell with the same symbol and a different style.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cell highlighted = Cell.BLANK.withStyle(Style.DEFAULT.withReverse(true));
     * }</pre>
     *
     * @param style the new appearance; must not be {@code null}
     * @return a new cell with this cell's symbol; never {@code null}
     * @throws NullPointerException if {@code style} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public Cell withStyle(@NotNull final Style style) {
        return new Cell(this.symbol, style);
    }

    /**
     * Rejects a non-empty symbol that a terminal cannot draw as exactly one glyph.
     *
     * <p>The checks run from cheapest to most expensive: unpaired surrogates and the number of
     * code points are found by one scan of the code units, which stops after
     * {@link #MAX_SYMBOL_CODE_POINTS} code points so that an over-long symbol costs no more than a
     * short one; control characters and the two separators by a scan of the code points; grapheme
     * segmentation is only needed when the symbol has more than one code point, and the width is
     * computed last. Surrogates are checked before segmentation because
     * {@link TextWidth#clusters(CharSequence)} would silently replace them with U+FFFD and hide
     * the error.</p>
     *
     * @param symbol the non-empty symbol to validate; must not be {@code null}
     * @throws IllegalArgumentException if {@code symbol} contains an unpaired surrogate, has more
     *                                  than {@link #MAX_SYMBOL_CODE_POINTS} code points, contains a
     *                                  control character, U+2028 or U+2029, is not exactly one
     *                                  grapheme cluster, or has a display width of zero
     */
    private static void validateSymbol(@NotNull final String symbol) {
        int codePoints = 0;
        for (int i = 0; i < symbol.length(); i++) {
            final char c = symbol.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= symbol.length() || !Character.isLowSurrogate(symbol.charAt(i + 1))) {
                    throw new IllegalArgumentException("symbol contains an unpaired surrogate at index " + i);
                }
                i++;
            } else if (Character.isLowSurrogate(c)) {
                throw new IllegalArgumentException("symbol contains an unpaired surrogate at index " + i);
            }
            codePoints++;
            if (codePoints > MAX_SYMBOL_CODE_POINTS) {
                throw new IllegalArgumentException(
                        "symbol has more than " + MAX_SYMBOL_CODE_POINTS + " code points");
            }
        }
        symbol.codePoints().forEach(codePoint -> {
            final int type = Character.getType(codePoint);
            if (type == Character.CONTROL) {
                throw new IllegalArgumentException(
                        "symbol contains control character U+" + String.format("%04X", codePoint));
            }
            if (TextWidth.isReplaced(codePoint, type)) {
                throw new IllegalArgumentException(
                        "symbol contains line or paragraph separator U+" + String.format("%04X", codePoint));
            }
        });
        if (codePoints > 1 && TextWidth.clusters(symbol).size() != 1) {
            throw new IllegalArgumentException("symbol must be exactly one grapheme cluster: " + symbol);
        }
        if (TextWidth.clusterWidth(symbol) == 0) {
            throw new IllegalArgumentException("symbol has zero display width");
        }
    }
}

package de.splatgames.aether.tui.view;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

/**
 * A rectangle of screen cells: its top-left corner and its extent.
 *
 * <p>A region is the answer of {@link Layout} to "where does this content land" and the natural
 * hit area of a {@link Hoverable}: a view lays out a button with
 * {@link Layout#place(Region, int, int, Align, Align)}, draws it at {@code (x, y)} and answers
 * {@link Hoverable#contains(int, int)} with {@link #contains(int, int)} of the same region.</p>
 *
 * <p>Coordinates are zero-based cells in the coordinate system of
 * {@link de.splatgames.aether.tui.render.ScreenBuffer} and
 * {@link de.splatgames.aether.tui.input.MouseEvent}: {@code x} counts columns from the left edge,
 * {@code y} rows from the top edge. The cells covered are the columns {@code x} to
 * {@code x + width - 1} and the rows {@code y} to {@code y + height - 1}.</p>
 *
 * <h2>Invariants</h2>
 * <ul>
 *   <li>No component is negative.</li>
 *   <li>{@code x + width} and {@code y + height} do not exceed {@link Integer#MAX_VALUE}, so the
 *       exclusive right and bottom edges can be computed without overflow.</li>
 *   <li>A region with a width or height of {@code 0} is {@linkplain #isEmpty() empty} and
 *       contains no cell.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable; freely shareable between threads.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * final class OkButton implements Hoverable {
 *     private Region bounds = new Region(0, 0, 0, 0);
 *     private boolean hovered;
 *
 *     void layout(Region dialog) {
 *         bounds = Layout.place(dialog, 6, 1, Align.CENTER, Align.END);
 *     }
 *
 *     void render(ScreenBuffer screen) {
 *         screen.putString(bounds.x(), bounds.y(), "[ OK ]", Style.DEFAULT.withReverse(hovered));
 *     }
 *
 *     @Override
 *     public boolean contains(int x, int y) {
 *         return bounds.contains(x, y);
 *     }
 *
 *     @Override
 *     public Cmd onHoverEnter() {
 *         hovered = true;
 *         return Cmd.none();
 *     }
 *
 *     @Override
 *     public Cmd onHoverExit() {
 *         hovered = false;
 *         return Cmd.none();
 *     }
 * }
 * }</pre>
 *
 * @param x      the column of the left edge; must not be negative
 * @param y      the row of the top edge; must not be negative
 * @param width  the number of columns; must not be negative
 * @param height the number of rows; must not be negative
 * @author Erik Pförtner
 * @see Layout
 * @see Hoverable
 * @since 0.1.0
 */
public record Region(@Range(from = 0, to = Integer.MAX_VALUE) int x,
                     @Range(from = 0, to = Integer.MAX_VALUE) int y,
                     @Range(from = 0, to = Integer.MAX_VALUE) int width,
                     @Range(from = 0, to = Integer.MAX_VALUE) int height) {

    /**
     * Validates the components.
     *
     * <p>The components are checked in the order {@code x}, {@code y}, {@code width},
     * {@code height}, then the horizontal extent before the vertical one, so the exception names
     * the first violation.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Region statusLine = new Region(0, 23, 80, 1);
     * // new Region(-1, 0, 10, 1) throws IllegalArgumentException("x must not be negative: -1")
     * }</pre>
     *
     * @param x      the column of the left edge; must not be negative
     * @param y      the row of the top edge; must not be negative
     * @param width  the number of columns; must not be negative
     * @param height the number of rows; must not be negative
     * @throws IllegalArgumentException if a component is negative (the message is
     *                                  {@code "<name> must not be negative: <value>"}), or if
     *                                  {@code x + width} or {@code y + height} exceeds
     *                                  {@link Integer#MAX_VALUE}
     */
    public Region {
        requireNotNegative("x", x);
        requireNotNegative("y", y);
        requireNotNegative("width", width);
        requireNotNegative("height", height);
        if ((long) x + width > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("x + width exceeds Integer.MAX_VALUE");
        }
        if ((long) y + height > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("y + height exceeds Integer.MAX_VALUE");
        }
    }

    /**
     * Returns whether a cell lies inside this region.
     *
     * <p>Any coordinates are accepted: negative values and values beyond the screen simply lie
     * outside. An {@linkplain #isEmpty() empty} region contains no cell.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Region box = new Region(0, 0, 3, 3);
     * box.contains(2, 2);    // true
     * box.contains(3, 0);    // false - the right edge is exclusive
     * box.contains(-1, 0);   // false
     * }</pre>
     *
     * @param column the zero-based column; any value
     * @param row    the zero-based row; any value
     * @return {@code true} if {@code x <= column < x + width} and {@code y <= row < y + height}
     */
    @Contract(pure = true)
    public boolean contains(final int column, final int row) {
        // The subtraction runs only after the lower bound holds, so it cannot overflow.
        return column >= this.x && column - this.x < this.width && row >= this.y && row - this.y < this.height;
    }

    /**
     * Returns whether this region covers no cell.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new Region(5, 5, 0, 3).isEmpty();   // true
     * new Region(5, 5, 1, 1).isEmpty();   // false
     * }</pre>
     *
     * @return {@code true} if the width or the height is {@code 0}
     */
    @Contract(pure = true)
    public boolean isEmpty() {
        return this.width == 0 || this.height == 0;
    }

    /**
     * Rejects a negative component.
     *
     * <p>A helper so that the four checks of the constructor produce the same message shape.</p>
     *
     * @param name  the component name used in the message; must not be {@code null}
     * @param value the component value
     * @throws IllegalArgumentException if {@code value} is negative
     */
    private static void requireNotNegative(@NotNull final String name, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must not be negative: " + value);
        }
    }
}

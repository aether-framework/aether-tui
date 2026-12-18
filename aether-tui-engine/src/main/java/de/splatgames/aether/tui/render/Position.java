package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.Range;

/**
 * A cell location on the screen: a zero-based column {@code x} and a zero-based row {@code y}.
 *
 * <p>The render layer uses {@code Position} wherever a location may be absent, most notably the
 * text cursor of a {@link Frame}, a {@link ScreenBuffer} and a {@link Diff}, which is an
 * {@code Optional<Position>}. A position only guarantees non-negative coordinates; whether it
 * lies inside a particular grid is checked by the operation that receives it.</p>
 *
 * <h2>Coordinate System</h2>
 * <ul>
 *   <li>{@code x} counts columns from the left edge, starting at {@code 0}.</li>
 *   <li>{@code y} counts rows from the top edge, starting at {@code 0}.</li>
 *   <li>The terminal's own 1-based, row-first addressing is an encoding detail of
 *       {@link AnsiWriter} and never leaks into this type.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable; freely shareable.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * ScreenBuffer buffer = new ScreenBuffer(80, 24);
 * int end = buffer.putString(2, 23, "> ", Style.DEFAULT);
 * buffer.setCursor(new Position(end, 23));
 * }</pre>
 *
 * @param x the zero-based column; must not be negative
 * @param y the zero-based row; must not be negative
 * @author Erik Pförtner
 * @see Frame#cursor()
 * @see ScreenBuffer#setCursor(Position)
 * @since 0.1.0
 */
public record Position(@Range(from = 0, to = Integer.MAX_VALUE) int x,
                       @Range(from = 0, to = Integer.MAX_VALUE) int y) {

    /**
     * Validates the coordinates.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Position origin = new Position(0, 0);
     * }</pre>
     *
     * @param x the zero-based column; must not be negative
     * @param y the zero-based row; must not be negative
     * @throws IllegalArgumentException if {@code x} or {@code y} is negative
     */
    public Position {
        if (x < 0) {
            throw new IllegalArgumentException("x must not be negative: " + x);
        }
        if (y < 0) {
            throw new IllegalArgumentException("y must not be negative: " + y);
        }
    }
}

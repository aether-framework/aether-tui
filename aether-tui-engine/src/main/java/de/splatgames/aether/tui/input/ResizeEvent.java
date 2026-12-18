package de.splatgames.aether.tui.input;

import org.jetbrains.annotations.Range;

/**
 * The terminal window now has the given size, in character cells.
 *
 * <p>Terminals do not report a resize in their input stream, so {@link InputDecoder} never
 * produces this event. It is created by whatever watches the terminal size, typically by
 * comparing the latest size with the previous one on every tick, and delivered alongside the
 * decoded input.</p>
 *
 * <h2>Component Order</h2>
 * <ul>
 *   <li>{@link #columns()} first - the horizontal extent, like the width of a
 *       {@code ScreenBuffer(width, height)};</li>
 *   <li>{@link #rows()} second - the vertical extent.</li>
 * </ul>
 * <p>The terminal module's {@code TerminalSize} is ordered the other way round, rows first. A
 * conversion swaps the components: {@code new ResizeEvent(size.columns(), size.rows())}.</p>
 *
 * <h2>Zero Dimensions</h2>
 * <p>Zero is valid: a pseudo terminal that nobody has sized yet reports {@code 0x0}. Negative
 * dimensions are rejected. No upper bound is enforced.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable; freely shareable between threads.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * ResizeEvent last = new ResizeEvent(80, 24);
 * ResizeEvent current = new ResizeEvent(120, 40);
 * if (!current.equals(last)) {
 *     ScreenBuffer buffer = new ScreenBuffer(current.columns(), current.rows());
 * }
 * }</pre>
 *
 * @param columns the number of character cells per line; must not be negative
 * @param rows    the number of text lines; must not be negative
 * @author Erik Pförtner
 * @see InputEvent
 * @since 0.1.0
 */
public record ResizeEvent(@Range(from = 0, to = Integer.MAX_VALUE) int columns,
                          @Range(from = 0, to = Integer.MAX_VALUE) int rows) implements InputEvent {

    /**
     * Validates the dimensions.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ResizeEvent size = new ResizeEvent(80, 24);   // 80 columns, 24 rows
     * ResizeEvent unsized = new ResizeEvent(0, 0);  // allowed
     * }</pre>
     *
     * @param columns the number of character cells per line; must not be negative
     * @param rows    the number of text lines; must not be negative
     * @throws IllegalArgumentException if {@code columns} or {@code rows} is negative; the
     *                                  message names the component
     */
    public ResizeEvent {
        if (columns < 0) {
            throw new IllegalArgumentException("columns must not be negative: " + columns);
        }
        if (rows < 0) {
            throw new IllegalArgumentException("rows must not be negative: " + rows);
        }
    }
}

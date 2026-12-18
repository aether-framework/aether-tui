package de.splatgames.aether.tui.terminal;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.Range;

/**
 * The size of a terminal window, measured in character cells.
 *
 * <p>A {@code TerminalSize} is an immutable snapshot of the dimensions an operating system
 * reported for a terminal at one moment. It is produced by {@link Terminal#size()}, which queries
 * the operating system on every call; callers that want to react to a resize compare the latest
 * snapshot with the previous one. Two snapshots with the same dimensions are
 * {@linkplain #equals(Object) equal}.</p>
 *
 * <h2>Component Order</h2>
 * <ul>
 *   <li>{@link #rows()} - the number of text lines (the vertical extent);</li>
 *   <li>{@link #columns()} - the number of character cells per line (the horizontal extent).</li>
 * </ul>
 * <p>The order is rows first, then columns, matching the way terminals address a cell.</p>
 *
 * <h2>Zero Dimensions</h2>
 * <p>A dimension of zero is valid: a freshly created pseudo terminal that nobody has sized yet
 * reports {@code 0x0}. Such a size is {@linkplain #isEmpty() empty}. Negative dimensions are
 * rejected. No upper bound is enforced, because platforms differ in their limits (Linux reports
 * up to {@code 65535}).</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Instances are immutable and therefore safe to share between threads.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * try (Terminal terminal = Terminal.open()) {
 *     TerminalSize size = terminal.size();
 *     if (size.isEmpty()) {
 *         System.err.println("terminal has no drawable area yet");
 *     } else {
 *         System.out.println(size.columns() + " columns x " + size.rows() + " rows");
 *     }
 * }
 * }</pre>
 *
 * @param rows    the number of text lines; must not be negative
 * @param columns the number of character cells per line; must not be negative
 * @author Erik Pförtner
 * @see Terminal#size()
 * @since 0.1.0
 */
public record TerminalSize(@Range(from = 0, to = Integer.MAX_VALUE) int rows,
                           @Range(from = 0, to = Integer.MAX_VALUE) int columns) {

    /**
     * Creates a terminal size and validates its dimensions.
     *
     * <p>Both dimensions may be zero; neither may be negative.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * TerminalSize size = new TerminalSize(24, 80);   // 24 rows, 80 columns
     * TerminalSize unsized = new TerminalSize(0, 0);  // allowed, isEmpty() is true
     * }</pre>
     *
     * @param rows    the number of text lines; must be {@code >= 0}
     * @param columns the number of character cells per line; must be {@code >= 0}
     * @throws IllegalArgumentException if {@code rows} or {@code columns} is negative; the message
     *                                  names the component and the rejected value, for example
     *                                  {@code "rows must not be negative: -1"}
     */
    public TerminalSize {
        if (rows < 0) {
            throw new IllegalArgumentException("rows must not be negative: " + rows);
        }
        if (columns < 0) {
            throw new IllegalArgumentException("columns must not be negative: " + columns);
        }
    }

    /**
     * Tells whether this size has no drawable area.
     *
     * <p>A size is empty when either dimension is zero. Renderers should skip drawing for an empty
     * size instead of treating it as an error; the terminal typically reports a real size once it
     * has been attached to a window.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new TerminalSize(0, 80).isEmpty();   // true
     * new TerminalSize(24, 0).isEmpty();   // true
     * new TerminalSize(24, 80).isEmpty();  // false
     * }</pre>
     *
     * @return {@code true} if {@code rows == 0} or {@code columns == 0}, otherwise {@code false}
     */
    @Contract(pure = true)
    public boolean isEmpty() {
        return this.rows == 0 || this.columns == 0;
    }
}

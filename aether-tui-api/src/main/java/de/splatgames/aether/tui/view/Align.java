package de.splatgames.aether.tui.view;

/**
 * Where content that is smaller than its space is placed along one axis.
 *
 * <p>{@code Align} is used for both axes: horizontally {@link #START} is the left edge and
 * {@link #END} the right edge, vertically {@link #START} is the top edge and {@link #END} the
 * bottom edge. {@link Layout} turns an alignment into a concrete offset.</p>
 *
 * <h2>Alignments - Quick Reference</h2>
 * <ul>
 *   <li>{@link #START} - offset {@code 0};</li>
 *   <li>{@link #CENTER} - the free space split in two, the odd cell going to the end side;</li>
 *   <li>{@link #END} - all free space before the content.</li>
 * </ul>
 * <p>Content larger than its space is always placed at offset {@code 0}, whatever the
 * alignment: the start of the content stays visible and the end is clipped.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Enum constants are immutable.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * @Override
 * public void render(ScreenBuffer screen) {
 *     ScreenBuffer toast = new ScreenBuffer(20, 1);
 *     toast.putString(1, 0, "Saved", Style.DEFAULT.withBold(true));
 *     Layout.draw(screen, toast.toFrame(), Align.END, Align.END);      // bottom-right corner
 *     int column = Layout.offset(screen.width(), 5, Align.CENTER);     // centered title column
 *     screen.putString(column, 0, "Title", Style.DEFAULT);
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Layout
 * @since 0.1.0
 */
public enum Align {

    /**
     * At the start of the axis: the left edge horizontally, the top edge vertically.
     */
    START,

    /**
     * In the middle of the axis; when the free space is odd, the extra cell lies after the
     * content.
     */
    CENTER,

    /**
     * At the end of the axis: the right edge horizontally, the bottom edge vertically.
     */
    END
}

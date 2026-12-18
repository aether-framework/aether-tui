package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.render.Frame;
import de.splatgames.aether.tui.render.ScreenBuffer;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.util.Objects;

/**
 * Alignment and centering arithmetic for placing content of a known size inside a space.
 *
 * <p>{@code Layout} is a stateless utility. It computes where content lands; it keeps no tree
 * of components and knows nothing about flexible sizes. A view calls it from {@code render} with
 * the sizes of the moment, so a resize is handled by the next render without any bookkeeping.</p>
 *
 * <h2>Operations</h2>
 * <ul>
 *   <li>{@link #offset(int, int, Align)} - the offset of content along one axis;</li>
 *   <li>{@link #place(Region, int, int, Align, Align)} - the region content covers inside an
 *       area;</li>
 *   <li>{@link #center(Region, int, int)} - {@code place} with both axes centered;</li>
 *   <li>{@link #draw(ScreenBuffer, Frame, Align, Align)} - draws a frame aligned on the whole
 *       screen and returns its visible footprint;</li>
 *   <li>{@link #drawCentered(ScreenBuffer, Frame)} - {@code draw} with both axes centered.</li>
 * </ul>
 *
 * <h2>Oversized Content</h2>
 * <p>Content larger than its space is placed at offset {@code 0} for every alignment. The start
 * of the content stays visible and the end is clipped; {@link Align#END} does not show the
 * tail.</p>
 *
 * <h2>Drawing Into a Part of the Screen</h2>
 * <p>{@link ScreenBuffer} clips only at its own edges, so there is no {@code draw} variant for an
 * area smaller than the screen: such a method could not keep content inside the area. To draw
 * into an area, compute the region with {@link #place(Region, int, int, Align, Align)} and draw
 * content that already fits it with {@link ScreenBuffer#draw(int, int, Frame)}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>All methods are static and keep no state. The arithmetic methods are thread-safe; the
 * {@code draw} methods write to a buffer and share its confinement.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * @Override
 * public void render(ScreenBuffer screen) {
 *     Style style = AetherContext.current().theme().baseStyle();
 *
 *     ScreenBuffer box = new ScreenBuffer(30, 5);
 *     box.fill(0, 0, 30, 5, new Cell(" ", style.withReverse(true)));
 *     box.putString(Layout.offset(30, 11, Align.CENTER), 1, "Quit Aether?", style.withReverse(true));
 *     Region dialog = Layout.drawCentered(screen, box.toFrame());
 *
 *     Region yes = Layout.place(dialog, 7, 1, Align.START, Align.END);
 *     screen.putString(yes.x() + 2, yes.y() - 1, "[ Yes ]", style);
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Align
 * @see Region
 * @since 0.1.0
 */
public final class Layout {

    /**
     * Prevents instantiation; {@code Layout} only has static methods.
     */
    private Layout() {
    }

    /**
     * Returns the offset of content along one axis.
     *
     * <p>{@link Align#START} gives {@code 0}, {@link Align#CENTER} gives half the free space
     * rounded down (the odd cell goes to the end side) and {@link Align#END} gives all of the
     * free space. Content larger than the available space gives {@code 0} for every alignment.
     * The result always lies in {@code [0, available]}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Layout.offset(7, 2, Align.CENTER);   // 2
     * Layout.offset(10, 3, Align.END);     // 7
     * Layout.offset(5, 9, Align.END);      // 0 - oversized content starts at the edge
     * }</pre>
     *
     * @param available the size of the space; must not be negative
     * @param content   the size of the content; must not be negative
     * @param align     the alignment; must not be {@code null}
     * @return the offset of the content's first cell from the start of the space
     * @throws NullPointerException     if {@code align} is {@code null}
     * @throws IllegalArgumentException if {@code available} or {@code content} is negative; the
     *                                  message names it
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public static int offset(
            @Range(from = 0, to = Integer.MAX_VALUE) final int available,
            @Range(from = 0, to = Integer.MAX_VALUE) final int content,
            @NotNull final Align align) {
        Objects.requireNonNull(align, "align");
        requireNotNegative("available", available);
        requireNotNegative("content", content);
        return switch (align) {
            case START -> 0;
            case CENTER -> Math.max(0, (available - content) / 2);
            case END -> Math.max(0, available - content);
        };
    }

    /**
     * Returns the part of an area that content of the given size covers when aligned in it.
     *
     * <p>The position is the area's corner plus the {@linkplain #offset(int, int, Align) offset}
     * along each axis; the extent is the content size clipped to the area. The result therefore
     * always lies inside {@code area}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Region area = new Region(10, 5, 20, 4);
     * Layout.place(area, 30, 2, Align.CENTER, Align.END);   // Region[x=10, y=7, width=20, height=2]
     * }</pre>
     *
     * @param area          the space to place the content in; must not be {@code null}
     * @param contentWidth  the content's width in columns; must not be negative
     * @param contentHeight the content's height in rows; must not be negative
     * @param horizontal    the horizontal alignment; must not be {@code null}
     * @param vertical      the vertical alignment; must not be {@code null}
     * @return a new region inside {@code area}; never {@code null}
     * @throws NullPointerException     if {@code area}, {@code horizontal} or {@code vertical} is
     *                                  {@code null}; the message names it
     * @throws IllegalArgumentException if {@code contentWidth} or {@code contentHeight} is
     *                                  negative; the message names it
     */
    @Contract(value = "_, _, _, _, _ -> new", pure = true)
    @NotNull
    public static Region place(@NotNull final Region area,
                               @Range(from = 0, to = Integer.MAX_VALUE) final int contentWidth,
                               @Range(from = 0, to = Integer.MAX_VALUE) final int contentHeight,
                               @NotNull final Align horizontal, @NotNull final Align vertical) {
        Objects.requireNonNull(area, "area");
        Objects.requireNonNull(horizontal, "horizontal");
        Objects.requireNonNull(vertical, "vertical");
        requireNotNegative("contentWidth", contentWidth);
        requireNotNegative("contentHeight", contentHeight);
        return new Region(
                area.x() + offset(area.width(), contentWidth, horizontal),
                area.y() + offset(area.height(), contentHeight, vertical),
                Math.min(contentWidth, area.width()),
                Math.min(contentHeight, area.height()));
    }

    /**
     * Returns the part of an area that content of the given size covers when centered in it.
     *
     * <p>Equivalent to {@code place(area, contentWidth, contentHeight, Align.CENTER,
     * Align.CENTER)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Layout.center(new Region(0, 0, 80, 24), 40, 10);   // Region[x=20, y=7, width=40, height=10]
     * }</pre>
     *
     * @param area          the space to center the content in; must not be {@code null}
     * @param contentWidth  the content's width in columns; must not be negative
     * @param contentHeight the content's height in rows; must not be negative
     * @return a new region inside {@code area}; never {@code null}
     * @throws NullPointerException     if {@code area} is {@code null}
     * @throws IllegalArgumentException if {@code contentWidth} or {@code contentHeight} is
     *                                  negative
     */
    @Contract(value = "_, _, _ -> new", pure = true)
    @NotNull
    public static Region center(@NotNull final Region area,
                                @Range(from = 0, to = Integer.MAX_VALUE) final int contentWidth,
                                @Range(from = 0, to = Integer.MAX_VALUE) final int contentHeight) {
        return place(area, contentWidth, contentHeight, Align.CENTER, Align.CENTER);
    }

    /**
     * Draws a frame aligned on the whole screen and returns where it landed.
     *
     * <p>The region is {@link #place(Region, int, int, Align, Align)} of the frame's size inside
     * the screen's area; the frame is drawn with {@link ScreenBuffer#draw(int, int, Frame)} at the
     * region's corner. The returned region is exactly the visible footprint, because the screen
     * clips at the same edges. Clipping follows the buffer's rules, so a wide character cut by the
     * right edge becomes a space, and the frame's cursor is copied when it lands on the
     * screen.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer screen = new ScreenBuffer(10, 5);
     * ScreenBuffer box = new ScreenBuffer(4, 2);
     * box.putString(0, 0, "ok", Style.DEFAULT);
     * Region at = Layout.draw(screen, box.toFrame(), Align.END, Align.START);   // Region[x=6, y=0, ...]
     * }</pre>
     *
     * @param screen     the buffer to draw into; must not be {@code null}
     * @param content    the frame to draw; must not be {@code null}
     * @param horizontal the horizontal alignment; must not be {@code null}
     * @param vertical   the vertical alignment; must not be {@code null}
     * @return a new region: the screen cells the frame covers; never {@code null}
     * @throws NullPointerException if an argument is {@code null}; the message names it
     */
    @Contract("_, _, _, _ -> new")
    @NotNull
    public static Region draw(@NotNull final ScreenBuffer screen, @NotNull final Frame content,
                              @NotNull final Align horizontal, @NotNull final Align vertical) {
        Objects.requireNonNull(screen, "screen");
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(horizontal, "horizontal");
        Objects.requireNonNull(vertical, "vertical");
        final Region region = place(new Region(0, 0, screen.width(), screen.height()),
                content.width(), content.height(), horizontal, vertical);
        screen.draw(region.x(), region.y(), content);
        return region;
    }

    /**
     * Draws a frame centered on the whole screen and returns where it landed.
     *
     * <p>Equivalent to {@code draw(screen, content, Align.CENTER, Align.CENTER)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer screen = new ScreenBuffer(10, 5);
     * Region at = Layout.drawCentered(screen, new ScreenBuffer(4, 2).toFrame());   // Region[x=3, y=1, ...]
     * }</pre>
     *
     * @param screen  the buffer to draw into; must not be {@code null}
     * @param content the frame to draw; must not be {@code null}
     * @return a new region: the screen cells the frame covers; never {@code null}
     * @throws NullPointerException if an argument is {@code null}; the message names it
     */
    @Contract("_, _ -> new")
    @NotNull
    public static Region drawCentered(@NotNull final ScreenBuffer screen, @NotNull final Frame content) {
        return draw(screen, content, Align.CENTER, Align.CENTER);
    }

    /**
     * Rejects a negative size.
     *
     * <p>Shared by the public methods so that every size argument produces the same message
     * shape as the {@link Region} constructor.</p>
     *
     * @param name  the argument name used in the message; must not be {@code null}
     * @param value the argument value
     * @throws IllegalArgumentException if {@code value} is negative
     */
    private static void requireNotNegative(@NotNull final String name, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must not be negative: " + value);
        }
    }
}

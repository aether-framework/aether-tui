package de.splatgames.aether.tui.widgets.internal;

import de.splatgames.aether.tui.input.KeyEvent;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.util.Objects;

/**
 * The selection movement and the sticky vertical window shared by the row-based widgets.
 *
 * <p>A list and a table move their single selection with the same keys and show the same window
 * of rows that follows the selection. Both computations have to be careful near
 * {@link Integer#MAX_VALUE} - a page step added to a large index overflows - so they are kept here
 * once, as pure functions of plain numbers.</p>
 *
 * <h2>Operations</h2>
 * <ul>
 *   <li>{@link #isNavigation(KeyEvent.SpecialKeyType)} - whether a special key moves the
 *       selection;</li>
 *   <li>{@link #target(KeyEvent.SpecialKeyType, int, int, int)} - the row a navigation key moves the
 *       selection to, clamped at both ends without wrapping;</li>
 *   <li>{@link #scrollTop(int, int, int, int)} - the first visible row after the selection or the
 *       content or the height changed.</li>
 * </ul>
 *
 * <h2>Performance Notes</h2>
 * <p>Every method is constant time and allocates nothing.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; every method may be called from any thread.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * int selected = 5;
 * int top = 0;
 * selected = RowNavigation.target(KeyEvent.SpecialKeyType.PAGE_DOWN, selected, 100, 10);   // 15
 * top = RowNavigation.scrollTop(top, selected, 100, 10);                                    // 6
 * }</pre>
 *
 * @author Erik Pförtner
 * @see KeyEvent.SpecialKeyType
 * @since 0.1.0
 */
@ApiStatus.Internal
public final class RowNavigation {

    /**
     * Prevents instantiation; the class only has static methods.
     */
    private RowNavigation() {
    }

    /**
     * Returns whether a special key moves a row selection.
     *
     * <p>Up, Down, Home, End, Page Up and Page Down do; every other special key does not. The
     * modifiers of the key are not considered here.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (RowNavigation.isNavigation(type) && modifiers.isNone()) {
     *     selected = RowNavigation.target(type, selected, count, page);
     * }
     * }</pre>
     *
     * @param type the special key; must not be {@code null}
     * @return {@code true} exactly for {@code UP}, {@code DOWN}, {@code HOME}, {@code END},
     *         {@code PAGE_UP} and {@code PAGE_DOWN}
     * @throws NullPointerException if {@code type} is {@code null}; the message is {@code "type"}
     */
    @Contract(pure = true)
    public static boolean isNavigation(@NotNull final KeyEvent.SpecialKeyType type) {
        Objects.requireNonNull(type, "type");
        return switch (type) {
            case UP, DOWN, HOME, END, PAGE_UP, PAGE_DOWN -> true;
            case ENTER, TAB, BACKSPACE, ESCAPE, LEFT, RIGHT, INSERT, DELETE -> false;
        };
    }

    /**
     * Returns the row a navigation key moves the selection to.
     *
     * <ul>
     *   <li>{@code UP} - one row up, staying at {@code 0};</li>
     *   <li>{@code DOWN} - one row down, staying at {@code count - 1};</li>
     *   <li>{@code HOME} - {@code 0}; {@code END} - {@code count - 1};</li>
     *   <li>{@code PAGE_UP} - {@code page} rows up, at least to {@code 0};</li>
     *   <li>{@code PAGE_DOWN} - {@code page} rows down, at most to {@code count - 1}.</li>
     * </ul>
     * <p>The selection never wraps around. The result may equal {@code selected}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * RowNavigation.target(KeyEvent.SpecialKeyType.PAGE_UP, 3, 10, 5);     // 0
     * RowNavigation.target(KeyEvent.SpecialKeyType.DOWN, 9, 10, 1);        // 9
     * }</pre>
     *
     * @param type     the navigation key; must not be {@code null}
     * @param selected the selected row, in {@code [0, count)}
     * @param count    the number of rows; must be positive
     * @param page     the number of rows a page step moves; must be positive
     * @return the new selected row, in {@code [0, count)}
     * @throws NullPointerException     if {@code type} is {@code null}; the message is {@code "type"}
     * @throws IllegalArgumentException if {@code count} is not positive, {@code selected} is outside
     *                                  {@code [0, count)}, {@code page} is not positive, or
     *                                  {@code type} is not a navigation key - checked in that order
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public static int target(@NotNull final KeyEvent.SpecialKeyType type,
                             @Range(from = 0, to = Integer.MAX_VALUE) final int selected,
                             @Range(from = 1, to = Integer.MAX_VALUE) final int count,
                             @Range(from = 1, to = Integer.MAX_VALUE) final int page) {
        Objects.requireNonNull(type, "type");
        if (count < 1) {
            throw new IllegalArgumentException("count must be positive: " + count);
        }
        if (selected < 0 || selected >= count) {
            throw new IllegalArgumentException("selected out of range [0, " + count + "): " + selected);
        }
        if (page < 1) {
            throw new IllegalArgumentException("page must be positive: " + page);
        }
        final int last = count - 1;
        return switch (type) {
            case UP -> Math.max(0, selected - 1);
            case DOWN -> selected == last ? selected : selected + 1;
            case HOME -> 0;
            case END -> last;
            case PAGE_UP -> selected <= page ? 0 : selected - page;
            // Compared as a distance first: selected + page itself may overflow.
            case PAGE_DOWN -> last - selected <= page ? last : selected + page;
            case ENTER, TAB, BACKSPACE, ESCAPE, LEFT, RIGHT, INSERT, DELETE ->
                    throw new IllegalArgumentException("not a navigation key: " + type);
        };
    }

    /**
     * Returns the first visible row of a sticky window of rows that follows a selection.
     *
     * <p>Starting from the previous first row {@code top}:</p>
     * <ol>
     *   <li>for zero rows or zero height the result is {@code 0};</li>
     *   <li>the window is pulled up so that no row is left empty at the bottom while rows are hidden
     *       above: the result is at most {@code max(0, count - height)};</li>
     *   <li>if the selection lies above the window, the window starts at the selection;</li>
     *   <li>if the selection lies below the window, the window ends at the selection.</li>
     * </ol>
     * <p>While the selection stays inside the window and the window needs no pulling up, {@code top}
     * is returned unchanged, so moving the selection inside the visible rows does not scroll.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * RowNavigation.scrollTop(0, 5, 10, 3);   // 3: rows 3, 4 and 5 are visible
     * RowNavigation.scrollTop(3, 4, 10, 3);   // 3: the selection is still visible
     * RowNavigation.scrollTop(7, 3, 4, 3);    // 1: only four rows are left
     * }</pre>
     *
     * @param top      the first visible row before the change; must not be negative
     * @param selected the selected row, in {@code [0, count)}, or {@code -1} for no selection
     * @param count    the number of rows; must not be negative
     * @param height   the number of visible rows; must not be negative
     * @return the new first visible row, in {@code [0, max(0, count - height)]}; the selection, if any,
     *         lies in {@code [result, result + height)} unless {@code height} is {@code 0}
     * @throws IllegalArgumentException if {@code top}, {@code count} or {@code height} is negative, or
     *                                  {@code selected} is outside {@code [-1, count)} - checked in that
     *                                  order
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public static int scrollTop(@Range(from = 0, to = Integer.MAX_VALUE) final int top,
                                @Range(from = -1, to = Integer.MAX_VALUE) final int selected,
                                @Range(from = 0, to = Integer.MAX_VALUE) final int count,
                                @Range(from = 0, to = Integer.MAX_VALUE) final int height) {
        requireNotNegative("top", top);
        requireNotNegative("count", count);
        requireNotNegative("height", height);
        if (selected < -1 || selected >= count) {
            throw new IllegalArgumentException("selected out of range [-1, " + count + "): " + selected);
        }
        if (height == 0 || count == 0) {
            return 0;
        }
        final int maxTop = count > height ? count - height : 0;
        int result = Math.min(top, maxTop);
        if (selected >= 0) {
            if (selected < result) {
                result = selected;
            } else if (selected - result >= height) {
                result = selected - height + 1;
            }
        }
        return result;
    }

    /**
     * Rejects a negative argument.
     *
     * <p>Shared by the checks of {@link #scrollTop(int, int, int, int)} so that their messages have
     * one form.</p>
     *
     * @param name  the parameter name used in the message; must not be {@code null}
     * @param value the argument to check
     * @throws IllegalArgumentException if {@code value} is negative
     */
    private static void requireNotNegative(@NotNull final String name, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must not be negative: " + value);
        }
    }
}

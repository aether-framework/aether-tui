package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;

import java.util.Arrays;
import java.util.Objects;
import java.util.Optional;

/**
 * An immutable snapshot of a screen: a grid of {@link Cell}s plus an optional text cursor.
 *
 * <p>A frame is what a render pass produces and what {@link Diff} compares. It is taken from a
 * {@link ScreenBuffer} with {@link ScreenBuffer#toFrame()} or created empty with
 * {@link #blank(int, int)}. Because a frame cannot change, the previous frame can be kept for
 * the next diff and a frame can be handed from the rendering thread to whichever thread writes
 * to the terminal.</p>
 *
 * <p>{@code Frame} is a class rather than a record because it owns a potentially large cell
 * array that must never be exposed; a record accessor would have to copy it on every call.</p>
 *
 * <h2>Grid Invariants</h2>
 * <ul>
 *   <li>A width-2 head at column {@code x} has {@code x + 1 < width()}, and the cell at
 *       {@code x + 1} is a continuation carrying the head's style.</li>
 *   <li>A continuation at column {@code x} has {@code x > 0} and a width-2 head at
 *       {@code x - 1}.</li>
 *   <li>A present cursor lies inside {@code [0, width()) x [0, height())}.</li>
 * </ul>
 * <p>No public operation can produce a frame that breaks them.</p>
 *
 * <h2>Accessors</h2>
 * <ul>
 *   <li>{@link #width()}, {@link #height()} - the dimensions; either may be zero.</li>
 *   <li>{@link #cell(int, int)} - one cell, including continuations.</li>
 *   <li>{@link #rowText(int)} - the visible text of a row, for assertions and debugging.</li>
 *   <li>{@link #cursor()}, {@link #withCursor(Position)}, {@link #withoutCursor()} - the text
 *       cursor.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable and therefore thread-safe.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * ScreenBuffer buffer = new ScreenBuffer(20, 2);
 * buffer.putString(0, 0, "Name: 漢字", Style.DEFAULT);
 * Frame frame = buffer.toFrame().withCursor(new Position(10, 0));
 *
 * frame.rowText(0);          // "Name: 漢字" followed by ten spaces
 * frame.cell(6, 0).width();  // 2
 * frame.cell(7, 0).isContinuation(); // true
 * }</pre>
 *
 * @author Erik Pförtner
 * @see ScreenBuffer#toFrame()
 * @see Diff
 * @since 0.1.0
 */
public final class Frame {

    /**
     * The number of columns; equal to the length of every row array.
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    private final int width;

    /**
     * The number of rows; equal to the length of {@link #rows}.
     */
    @Range(from = 0, to = Integer.MAX_VALUE)
    private final int height;

    /**
     * The cell grid, indexed {@code rows[y][x]}.
     *
     * <p>Never handed out and never written after construction, which is what makes the frame
     * immutable. Frames derived with {@link #withCursor(Position)} and {@link #withoutCursor()}
     * share this array rather than copying it.</p>
     */
    @NotNull
    private final Cell[][] rows;

    /**
     * The text cursor, or an empty optional if the frame shows none; a present cursor lies
     * inside the grid.
     */
    @NotNull
    private final Optional<Position> cursor;

    /**
     * Wraps a grid without copying it; callers pass an array nobody else references and that
     * already satisfies the grid invariants.
     *
     * <p>The constructor is package-private and performs no validation because its only callers,
     * the factories of this class and {@link ScreenBuffer#toFrame()}, construct the grid
     * themselves and already guarantee every invariant; checking again would cost a pass over
     * every cell per frame.</p>
     *
     * @param width  the number of columns; not negative and equal to the length of every row
     * @param height the number of rows; not negative and equal to {@code rows.length}
     * @param rows   the cell grid, indexed {@code rows[y][x]}; must not be {@code null}, must not
     *               contain {@code null} and must not be modified by anyone afterwards
     * @param cursor the text cursor inside the grid, or empty; must not be {@code null}
     */
    Frame(@Range(from = 0, to = Integer.MAX_VALUE) final int width,
          @Range(from = 0, to = Integer.MAX_VALUE) final int height,
          @NotNull final Cell[][] rows, @NotNull final Optional<Position> cursor) {
        this.width = width;
        this.height = height;
        this.rows = rows;
        this.cursor = cursor;
    }

    /**
     * Returns a frame of the given size in which every cell is {@link Cell#BLANK} and no cursor
     * is shown.
     *
     * <p>A blank frame is the natural "previous" frame right after the screen has been cleared,
     * and a zero-sized frame is valid for a terminal that reports no size.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Frame empty = Frame.blank(80, 24);
     * empty.cell(0, 0).equals(Cell.BLANK); // true
     * }</pre>
     *
     * @param width  the number of columns; zero allowed
     * @param height the number of rows; zero allowed
     * @return a new blank frame; never {@code null}
     * @throws IllegalArgumentException if {@code width} or {@code height} is negative
     */
    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    public static Frame blank(@Range(from = 0, to = Integer.MAX_VALUE) final int width,
                              @Range(from = 0, to = Integer.MAX_VALUE) final int height) {
        return new Frame(width, height, blankRows(width, height), Optional.empty());
    }

    /**
     * Allocates a grid of the given size in which every cell is {@link Cell#BLANK}.
     *
     * <p>Shared by {@link #blank(int, int)} and the {@link ScreenBuffer} constructor so that a new
     * buffer and a blank frame validate their size identically and start from equal grids.</p>
     *
     * @param width  the number of columns; zero allowed
     * @param height the number of rows; zero allowed
     * @return a new grid of {@code height} row arrays of length {@code width}; never {@code null}
     * @throws IllegalArgumentException if {@code width} or {@code height} is negative
     */
    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    static Cell[][] blankRows(@Range(from = 0, to = Integer.MAX_VALUE) final int width,
                              @Range(from = 0, to = Integer.MAX_VALUE) final int height) {
        if (width < 0) {
            throw new IllegalArgumentException("width must not be negative: " + width);
        }
        if (height < 0) {
            throw new IllegalArgumentException("height must not be negative: " + height);
        }
        final Cell[][] rows = new Cell[height][width];
        for (final Cell[] row : rows) {
            Arrays.fill(row, Cell.BLANK);
        }
        return rows;
    }

    /**
     * Returns the number of columns.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Frame.blank(80, 24).width(); // 80
     * }</pre>
     *
     * @return the width, never negative
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int width() {
        return this.width;
    }

    /**
     * Returns the number of rows.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Frame.blank(80, 24).height(); // 24
     * }</pre>
     *
     * @return the height, never negative
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    public int height() {
        return this.height;
    }

    /**
     * Returns the cell at the given location.
     *
     * <p>The right-hand column of a width-2 character returns its continuation cell.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Frame frame = Frame.blank(3, 1);
     * Cell first = frame.cell(0, 0); // Cell.BLANK
     * }</pre>
     *
     * @param x the zero-based column, {@code 0 <= x < width()}
     * @param y the zero-based row, {@code 0 <= y < height()}
     * @return the cell; never {@code null}
     * @throws IndexOutOfBoundsException if {@code x} or {@code y} is outside the frame
     */
    @Contract(pure = true)
    @NotNull
    public Cell cell(@Range(from = 0, to = Integer.MAX_VALUE) final int x,
                     @Range(from = 0, to = Integer.MAX_VALUE) final int y) {
        Objects.checkIndex(y, this.height);
        Objects.checkIndex(x, this.width);
        return this.rows[y][x];
    }

    /**
     * Returns the concatenated symbols of one row, skipping continuation cells.
     *
     * <p>Styles are ignored. The result is meant for tests and debugging output, for example to
     * assert what a view rendered without comparing cell by cell.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer buffer = new ScreenBuffer(4, 1);
     * buffer.putString(0, 0, "漢a", Style.DEFAULT);
     * buffer.toFrame().rowText(0); // "漢a " - three symbols for four columns
     * }</pre>
     *
     * @param y the zero-based row, {@code 0 <= y < height()}
     * @return the row's text; empty for a zero-width frame; never {@code null}
     * @throws IndexOutOfBoundsException if {@code y} is outside the frame
     */
    @Contract(pure = true)
    @NotNull
    public String rowText(@Range(from = 0, to = Integer.MAX_VALUE) final int y) {
        Objects.checkIndex(y, this.height);
        final StringBuilder text = new StringBuilder(this.width);
        for (final Cell cell : this.rows[y]) {
            text.append(cell.symbol());
        }
        return text.toString();
    }

    /**
     * Returns the text cursor, if the frame shows one.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Frame.blank(10, 1).cursor().isPresent(); // false
     * }</pre>
     *
     * @return the cursor location, or an empty optional if the cursor is hidden; never
     *         {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<Position> cursor() {
        return this.cursor;
    }

    /**
     * Returns a frame with the same cells and the cursor shown at the given location.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Frame prompt = Frame.blank(10, 1).withCursor(new Position(2, 0));
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>The cell grid is shared with this frame, not copied; this is safe because neither frame
     * can change it.</p>
     *
     * @param cursor the cursor location; must not be {@code null}
     * @return a new frame; never {@code null}
     * @throws NullPointerException     if {@code cursor} is {@code null}
     * @throws IllegalArgumentException if {@code cursor} lies outside the frame, which is always
     *                                  the case for a frame of zero width or height
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public Frame withCursor(@NotNull final Position cursor) {
        Objects.requireNonNull(cursor, "cursor");
        if (cursor.x() >= this.width || cursor.y() >= this.height) {
            throw new IllegalArgumentException(
                    "cursor " + cursor + " outside frame of size " + this.width + "x" + this.height);
        }
        return new Frame(this.width, this.height, this.rows, Optional.of(cursor));
    }

    /**
     * Returns a frame with the same cells and no cursor.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Frame hidden = Frame.blank(10, 1).withCursor(new Position(0, 0)).withoutCursor();
     * }</pre>
     *
     * @return a new frame sharing this frame's cells; never {@code null}
     */
    @Contract(value = "-> new", pure = true)
    @NotNull
    public Frame withoutCursor() {
        return new Frame(this.width, this.height, this.rows, Optional.empty());
    }

    /**
     * Compares frames by size, every cell and the cursor.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Frame.blank(2, 2).equals(Frame.blank(2, 2)); // true
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Linear in the number of cells.</p>
     *
     * @param other the object to compare with; may be {@code null}
     * @return {@code true} if {@code other} is a {@code Frame} with the same width, height, cells
     *         and cursor
     */
    @Override
    @Contract(value = "null -> false", pure = true)
    public boolean equals(@Nullable final Object other) {
        if (this == other) {
            return true;
        }
        return other instanceof Frame that
                && this.width == that.width
                && this.height == that.height
                && this.cursor.equals(that.cursor)
                && Arrays.deepEquals(this.rows, that.rows);
    }

    /**
     * Returns a hash code consistent with {@link #equals(Object)}.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Frame.blank(2, 2).hashCode() == Frame.blank(2, 2).hashCode(); // true
     * }</pre>
     *
     * @return a hash over size, cells and cursor
     */
    @Override
    @Contract(pure = true)
    public int hashCode() {
        return Objects.hash(this.width, this.height, Arrays.deepHashCode(this.rows), this.cursor);
    }

    /**
     * Returns a short description with the size and cursor, without cell contents.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Frame.blank(80, 24).toString(); // "Frame[width=80, height=24, cursor=Optional.empty]"
     * }</pre>
     *
     * @return the description; never {@code null}
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public String toString() {
        return "Frame[width=" + this.width + ", height=" + this.height + ", cursor=" + this.cursor + "]";
    }
}

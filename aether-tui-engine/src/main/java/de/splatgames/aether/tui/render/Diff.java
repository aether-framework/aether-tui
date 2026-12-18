package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * The operations that turn the terminal from showing one {@link Frame} into showing the next:
 * optionally clear the screen, write a list of cells, and place or hide the cursor.
 *
 * <p>A diff is pure data, independent of any terminal. {@link AnsiWriter} encodes it into bytes.
 * Keeping the two apart means the diffing logic is tested by comparing values, and the encoding
 * by comparing bytes, without a real terminal in either case.</p>
 *
 * <h2>Creating a Diff</h2>
 * <ul>
 *   <li>{@link #full(Frame)} - repaint everything: clear the screen and write every cell that is
 *       not {@link Cell#BLANK}. Used for the first frame, after a resize, and after any write
 *       that may have failed half way.</li>
 *   <li>{@link #between(Frame, Frame)} - write only the cells that differ. Falls back to
 *       {@link #full(Frame)} when the frames differ in size.</li>
 *   <li>The canonical constructor - for tests and custom renderers; it validates that the
 *       changes fit the size, are in row-major order and do not overlap.</li>
 * </ul>
 *
 * <h2>Components</h2>
 * <ul>
 *   <li>{@code width}, {@code height} - the size of the target frame.</li>
 *   <li>{@code clearScreen} - whether the screen is reset and erased before any change.</li>
 *   <li>{@code changes} - the head cells to write, row by row, left to right. Continuation cells
 *       never appear: writing a wide head covers both of its columns.</li>
 *   <li>{@code cursor} - where the cursor is shown after the changes, or empty to leave it
 *       hidden.</li>
 *   <li>{@code cursorChanged} - whether the cursor differs from the previous frame's.</li>
 * </ul>
 *
 * <h2>Contract with the Terminal</h2>
 * <p>{@link #between(Frame, Frame)} is only correct if {@code previous} is what the terminal
 * actually shows. If writing a diff failed or was only partly written, the terminal's content is
 * unknown and the next diff must be {@link #full(Frame)}.</p>
 *
 * <h2>Performance Notes</h2>
 * <p>{@link #between(Frame, Frame)} compares every cell once, which is linear in
 * {@code width * height}; for an unchanged screen it allocates only an empty change list and the
 * result.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Immutable; the change list is an unmodifiable copy. A diff may be created on the event loop
 * and encoded on another thread.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * ScreenBuffer buffer = new ScreenBuffer(80, 24);
 * Frame shown = null;
 * for (String status : List.of("loading", "ready")) {
 *     buffer.clear();
 *     buffer.putString(0, 23, status, Style.DEFAULT);
 *     Frame next = buffer.toFrame();
 *     Diff diff = shown == null ? Diff.full(next) : Diff.between(shown, next);
 *     try {
 *         AnsiWriter.write(diff, System.out);
 *         shown = next;
 *     } catch (IOException e) {
 *         shown = null; // terminal content unknown: repaint fully next time
 *     }
 * }
 * }</pre>
 *
 * @param width         the number of columns of the target frame; must not be negative
 * @param height        the number of rows of the target frame; must not be negative
 * @param clearScreen   whether the screen is reset and erased before the changes
 * @param changes       the cells to write in row-major order without overlap; must not be
 *                      {@code null} or contain {@code null}; the accessor returns an unmodifiable
 *                      copy
 * @param cursor        the cursor location after the changes, or empty to keep it hidden; must
 *                      not be {@code null}
 * @param cursorChanged whether the cursor differs from the previously shown frame
 * @author Erik Pförtner
 * @see AnsiWriter
 * @see Frame
 * @since 0.1.0
 */
public record Diff(@Range(from = 0, to = Integer.MAX_VALUE) int width,
                   @Range(from = 0, to = Integer.MAX_VALUE) int height,
                   boolean clearScreen, @NotNull @Unmodifiable List<Change> changes,
                   @NotNull Optional<Position> cursor, boolean cursorChanged) {

    /**
     * Validates the components and copies the change list.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Diff diff = new Diff(10, 1, false,
     *         List.of(new Diff.Change(0, 0, new Cell("a", Style.DEFAULT))),
     *         Optional.empty(), false);
     * }</pre>
     *
     * @param width         the number of columns; must not be negative
     * @param height        the number of rows; must not be negative
     * @param clearScreen   whether the screen is erased first
     * @param changes       the cells to write; must not be {@code null} or contain {@code null}
     * @param cursor        the cursor location or empty; must not be {@code null}
     * @param cursorChanged whether the cursor differs from the previous frame
     * @throws IllegalArgumentException if {@code width} or {@code height} is negative; if a
     *                                  change does not fit ({@code x + cell.width() > width} or
     *                                  {@code y >= height}); if the changes are not in strictly
     *                                  row-major order or overlap; or if a present cursor lies
     *                                  outside the size
     * @throws NullPointerException     if {@code changes}, one of its elements or
     *                                  {@code cursor} is {@code null}
     */
    public Diff {
        if (width < 0) {
            throw new IllegalArgumentException("width must not be negative: " + width);
        }
        if (height < 0) {
            throw new IllegalArgumentException("height must not be negative: " + height);
        }
        Objects.requireNonNull(changes, "changes");
        Objects.requireNonNull(cursor, "cursor");
        changes = List.copyOf(changes);
        Change previous = null;
        for (final Change change : changes) {
            if ((long) change.x() + change.cell().width() > width || change.y() >= height) {
                throw new IllegalArgumentException(
                        "change at (" + change.x() + ", " + change.y() + ") does not fit " + width + "x" + height);
            }
            if (previous != null) {
                final boolean after = change.y() > previous.y()
                        || (change.y() == previous.y()
                        && change.x() >= (long) previous.x() + previous.cell().width());
                if (!after) {
                    throw new IllegalArgumentException("changes must be in row-major order without overlap: ("
                            + previous.x() + ", " + previous.y() + ") then (" + change.x() + ", " + change.y() + ")");
                }
            }
            previous = change;
        }
        if (cursor.isPresent() && (cursor.get().x() >= width || cursor.get().y() >= height)) {
            throw new IllegalArgumentException(
                    "cursor " + cursor.get() + " outside size " + width + "x" + height);
        }
    }

    /**
     * Returns the diff that repaints a frame from scratch.
     *
     * <p>The screen is cleared, which leaves every cell showing {@link Cell#BLANK}; the changes
     * are therefore exactly the head cells of {@code next} that are not {@code Cell.BLANK}, in
     * row-major order. The cursor is taken from {@code next} and marked as changed.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer buffer = new ScreenBuffer(80, 24);
     * buffer.putString(0, 0, "Welcome", Style.DEFAULT);
     * Diff diff = Diff.full(buffer.toFrame()); // clearScreen, 7 changes
     * }</pre>
     *
     * @param next the frame to show; must not be {@code null}
     * @return a diff with {@code clearScreen} and {@code cursorChanged} set; never {@code null}
     * @throws NullPointerException if {@code next} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public static Diff full(@NotNull final Frame next) {
        Objects.requireNonNull(next, "next");
        final List<Change> changes = new ArrayList<>();
        for (int y = 0; y < next.height(); y++) {
            for (int x = 0; x < next.width(); x++) {
                final Cell cell = next.cell(x, y);
                if (!cell.isContinuation() && !cell.equals(Cell.BLANK)) {
                    changes.add(new Change(x, y, cell));
                }
            }
        }
        return new Diff(next.width(), next.height(), true, changes, next.cursor(), true);
    }

    /**
     * Returns the diff from a frame the terminal shows to the next frame.
     *
     * <p>If the frames differ in width or height, this is {@link #full(Frame) full(next)}.
     * Otherwise the screen is not cleared, the changes are the head cells of {@code next} that
     * differ from the cell at the same location in {@code previous} (in row-major order), the
     * cursor is taken from {@code next}, and {@code cursorChanged} tells whether it differs from
     * {@code previous}'s cursor.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Frame previous = Frame.blank(10, 1);
     * ScreenBuffer buffer = new ScreenBuffer(10, 1);
     * buffer.putString(0, 0, "hi", Style.DEFAULT);
     * Diff diff = Diff.between(previous, buffer.toFrame()); // two changes, no clear
     * }</pre>
     *
     * @param previous the frame the terminal currently shows; must not be {@code null}
     * @param next     the frame to show; must not be {@code null}
     * @return the diff; {@link #isEmpty()} if the frames are equal; never {@code null}
     * @throws NullPointerException if {@code previous} or {@code next} is {@code null}
     */
    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    public static Diff between(@NotNull final Frame previous, @NotNull final Frame next) {
        Objects.requireNonNull(previous, "previous");
        Objects.requireNonNull(next, "next");
        if (previous.width() != next.width() || previous.height() != next.height()) {
            return full(next);
        }
        final List<Change> changes = new ArrayList<>();
        for (int y = 0; y < next.height(); y++) {
            for (int x = 0; x < next.width(); x++) {
                final Cell cell = next.cell(x, y);
                if (!cell.isContinuation() && !cell.equals(previous.cell(x, y))) {
                    changes.add(new Change(x, y, cell));
                }
            }
        }
        return new Diff(next.width(), next.height(), false, changes, next.cursor(),
                !previous.cursor().equals(next.cursor()));
    }

    /**
     * Returns whether applying this diff would change nothing.
     *
     * <p>An empty diff needs no output at all; {@link AnsiWriter} produces zero bytes for it.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Frame frame = Frame.blank(10, 1);
     * Diff.between(frame, frame).isEmpty(); // true
     * }</pre>
     *
     * @return {@code true} if the screen is not cleared, there are no changes and the cursor did
     *         not change
     */
    @Contract(pure = true)
    public boolean isEmpty() {
        return !this.clearScreen && this.changes.isEmpty() && !this.cursorChanged;
    }

    /**
     * One head cell to write at a location.
     *
     * <h2>Example</h2>
     * <pre>{@code
     * Diff.Change change = new Diff.Change(4, 2, new Cell("x", Style.DEFAULT));
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @param x    the zero-based column; must not be negative
     * @param y    the zero-based row; must not be negative
     * @param cell the head cell; must not be {@code null} or a continuation
     * @author Erik Pförtner
     */
    public record Change(@Range(from = 0, to = Integer.MAX_VALUE) int x,
                         @Range(from = 0, to = Integer.MAX_VALUE) int y,
                         @NotNull Cell cell) {

        /**
         * Validates the change.
         *
         * @param x    the zero-based column; must not be negative
         * @param y    the zero-based row; must not be negative
         * @param cell the head cell; must not be {@code null} or a continuation
         * @throws IllegalArgumentException if {@code x} or {@code y} is negative, or {@code cell}
         *                                  is a continuation
         * @throws NullPointerException     if {@code cell} is {@code null}
         */
        public Change {
            if (x < 0) {
                throw new IllegalArgumentException("x must not be negative: " + x);
            }
            if (y < 0) {
                throw new IllegalArgumentException("y must not be negative: " + y);
            }
            Objects.requireNonNull(cell, "cell");
            if (cell.isContinuation()) {
                throw new IllegalArgumentException("a change cannot write a continuation cell");
            }
        }
    }
}

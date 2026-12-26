package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.UnaryOperator;

/**
 * A mutable grid of {@link Cell}s that a render pass draws into, plus the text cursor.
 *
 * <p>Aether TUI renders in immediate mode: every frame, the current application state is drawn
 * into a buffer from scratch, the buffer is snapshotted with {@link #toFrame()}, and
 * {@link Diff#between(Frame, Frame)} works out what changed since the previous frame. The
 * buffer itself never touches the terminal.</p>
 *
 * <h2>Drawing Operations</h2>
 * <ul>
 *   <li>{@link #set(int, int, Cell)} - write one cell; strict about bounds.</li>
 *   <li>{@link #putString(int, int, String, Style)} - write text; clips silently, measures with
 *       {@link TextWidth}, replaces control characters.</li>
 *   <li>{@link #fill(int, int, int, int, Cell)} - fill a rectangle with one cell; clips.</li>
 *   <li>{@link #restyle(int, int, int, int, UnaryOperator)} - change the style of a rectangle
 *       without changing its text, for highlights and selections; clips.</li>
 *   <li>{@link #draw(int, int, Frame)} - copy another frame, for composing a child view's output;
 *       clips.</li>
 *   <li>{@link #clear()} - reset every cell and hide the cursor.</li>
 * </ul>
 *
 * <h2>Cursor</h2>
 * <p>{@link #setCursor(Position)} shows the text cursor at a cell, {@link #hideCursor()} hides it,
 * {@link #cursor()} reads it. A new or cleared buffer has no cursor.</p>
 *
 * <h2>Wide Characters</h2>
 * <p>A width-2 character occupies its own column and a continuation cell to its right. Every
 * operation keeps such pairs intact: overwriting either half of a pair replaces the other half
 * with a space in the old style, and a wide character that does not fit at the edge of the
 * buffer or of a clipped region is drawn as a styled space instead. The buffer therefore always
 * satisfies the grid invariants documented on {@link Frame}.</p>
 *
 * <h2>Performance Notes</h2>
 * <p>The grid is allocated once. Drawing allocates only the cells it stores and, for text, the
 * segmentation; {@link #toFrame()} copies the whole grid, which is proportional to
 * {@code width * height}.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Not thread-safe. A buffer is confined to the thread that renders the frame, which in an
 * Aether TUI application is the event-loop thread. Hand the immutable result of
 * {@link #toFrame()} to other threads instead of the buffer.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * Theme theme = Theme.dark();
 * ScreenBuffer buffer = new ScreenBuffer(40, 5);
 * buffer.fill(0, 0, 40, 5, new Cell(" ", theme.baseStyle()));
 * buffer.putString(1, 0, "Select a file", theme.baseStyle().withBold(true));
 * buffer.putString(3, 2, "report.txt", theme.baseStyle());
 * buffer.putString(3, 3, "報告.txt", theme.baseStyle());
 * buffer.restyle(1, 3, 38, 1, style -> style.withBackground(theme.accent()));
 * int end = buffer.putString(1, 4, "> ", theme.baseStyle());
 * buffer.setCursor(new Position(end, 4));
 *
 * Frame frame = buffer.toFrame();
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Frame
 * @see Diff
 * @see TextWidth
 * @since 0.1.0
 */
public final class ScreenBuffer {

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
     * The cell grid, indexed {@code rows[y][x]}; always satisfies the grid invariants of
     * {@link Frame}.
     *
     * <p>The outer array and the row arrays are allocated once and mutated in place by the
     * drawing operations; {@link #toFrame()} copies the rows so that no frame ever shares them.
     * Confined to the rendering thread like the whole buffer.</p>
     */
    @NotNull
    private final Cell[][] rows;

    /**
     * The text cursor, or an empty optional if none is shown; a present cursor lies inside the
     * grid.
     *
     * <p>Not {@code final} because {@link #setCursor(Position)}, {@link #hideCursor()},
     * {@link #draw(int, int, Frame)} and {@link #clear()} replace it. Confined to the rendering
     * thread like the whole buffer.</p>
     */
    @NotNull
    private Optional<Position> cursor;

    /**
     * Creates a buffer of the given size in which every cell is {@link Cell#BLANK} and no cursor
     * is shown.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer buffer = new ScreenBuffer(80, 24);
     * }</pre>
     *
     * @param width  the number of columns; zero allowed
     * @param height the number of rows; zero allowed
     * @throws IllegalArgumentException if {@code width} or {@code height} is negative
     */
    public ScreenBuffer(@Range(from = 0, to = Integer.MAX_VALUE) final int width,
                        @Range(from = 0, to = Integer.MAX_VALUE) final int height) {
        this.rows = Frame.blankRows(width, height);
        this.width = width;
        this.height = height;
        this.cursor = Optional.empty();
    }

    /**
     * Returns the number of columns.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new ScreenBuffer(80, 24).width(); // 80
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
     * new ScreenBuffer(80, 24).height(); // 24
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
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer buffer = new ScreenBuffer(3, 1);
     * buffer.putString(0, 0, "ab", Style.DEFAULT);
     * buffer.get(1, 0).symbol(); // "b"
     * }</pre>
     *
     * @param x the zero-based column, {@code 0 <= x < width()}
     * @param y the zero-based row, {@code 0 <= y < height()}
     * @return the cell, possibly a continuation; never {@code null}
     * @throws IndexOutOfBoundsException if {@code x} or {@code y} is outside the buffer
     */
    @Contract(pure = true)
    @NotNull
    public Cell get(@Range(from = 0, to = Integer.MAX_VALUE) final int x,
                    @Range(from = 0, to = Integer.MAX_VALUE) final int y) {
        Objects.checkIndex(y, this.height);
        Objects.checkIndex(x, this.width);
        return this.rows[y][x];
    }

    /**
     * Writes one head cell.
     *
     * <p>Unlike the other drawing operations, {@code set} does not clip: the location must be
     * inside the buffer and a width-2 cell must fit. Wide pairs affected by the write are
     * repaired before the cell is stored:</p>
     * <ol>
     *   <li>if the target is the continuation of a wide character, that character's column
     *       becomes a space in its style;</li>
     *   <li>if the target holds a wide character, its continuation column becomes a space in its
     *       style;</li>
     *   <li>if the new cell is wide and the column to its right holds another wide character,
     *       that character's continuation becomes a space in its style; the right-hand column then
     *       becomes the new cell's continuation.</li>
     * </ol>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer buffer = new ScreenBuffer(4, 1);
     * buffer.set(0, 0, new Cell("漢", Style.DEFAULT)); // columns 0 and 1
     * buffer.set(1, 0, new Cell("x", Style.DEFAULT));  // column 0 becomes " "
     * }</pre>
     *
     * @param x    the zero-based column, {@code 0 <= x < width()}
     * @param y    the zero-based row, {@code 0 <= y < height()}
     * @param cell the head cell to write; must not be {@code null}
     * @throws IndexOutOfBoundsException if {@code x} or {@code y} is outside the buffer
     * @throws NullPointerException      if {@code cell} is {@code null}
     * @throws IllegalArgumentException  if {@code cell} is a continuation, or has width 2 and
     *                                   {@code x} is the last column
     */
    public void set(@Range(from = 0, to = Integer.MAX_VALUE) final int x,
                    @Range(from = 0, to = Integer.MAX_VALUE) final int y,
                    @NotNull final Cell cell) {
        Objects.checkIndex(y, this.height);
        Objects.checkIndex(x, this.width);
        Objects.requireNonNull(cell, "cell");
        if (cell.isContinuation()) {
            throw new IllegalArgumentException("a continuation cell cannot be set directly");
        }
        final int cellWidth = cell.width();
        if (cellWidth == 2 && x == this.width - 1) {
            throw new IllegalArgumentException("a width-2 cell does not fit in the last column " + x);
        }
        final Cell[] row = this.rows[y];
        final Cell old = row[x];
        if (old.isContinuation()) {
            row[x - 1] = new Cell(" ", row[x - 1].style());
        } else if (old.width() == 2) {
            row[x + 1] = new Cell(" ", row[x + 1].style());
        }
        if (cellWidth == 2) {
            final Cell right = row[x + 1];
            if (!right.isContinuation() && right.width() == 2) {
                row[x + 2] = new Cell(" ", row[x + 2].style());
            }
            row[x + 1] = Cell.continuation(cell.style());
        }
        row[x] = cell;
    }

    /**
     * Writes text starting at a column, one grapheme cluster per cell, and returns the column
     * after it.
     *
     * <p>The text is sanitized first: every control character (including {@code '\n'},
     * {@code '\t'} and {@code ESC}), U+2028 LINE SEPARATOR, U+2029 PARAGRAPH SEPARATOR and every
     * unpaired surrogate becomes a U+FFFD cell. Text is never interpreted; line breaks and escape
     * sequences are not honored. The sanitized text is split into grapheme clusters and each
     * cluster is written at the current column, which then advances by the cluster's width:</p>
     * <ul>
     *   <li>a cluster of more than {@link Cell#MAX_SYMBOL_CODE_POINTS} code points keeps its first
     *       {@code MAX_SYMBOL_CODE_POINTS} code points, and its width is theirs;</li>
     *   <li>zero-width clusters are skipped and do not advance;</li>
     *   <li>if {@code y} is outside the buffer, nothing is written;</li>
     *   <li>clusters entirely left or right of the buffer are not written;</li>
     *   <li>a wide cluster whose right half is at column {@code 0} (its left half would be at
     *       column {@code -1}) is written as a space in {@code style} at column {@code 0};</li>
     *   <li>a wide cluster starting in the last column is written as a space in {@code style}
     *       there;</li>
     *   <li>everything else is written with {@link #set(int, int, Cell)}.</li>
     * </ul>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer buffer = new ScreenBuffer(10, 1);
     * int end = buffer.putString(0, 0, "漢字!", Style.DEFAULT); // end == 5
     * buffer.putString(end, 0, " ok", Style.DEFAULT.withBold(true));
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Linear in the length of the whole text, also of the part right of the buffer, because the
     * returned column counts it. To draw a long text into a narrow space, pass only the part that
     * fits; the widgets do this already.</p>
     *
     * @param x     the column of the first cluster; any value, including negative or beyond
     *              the right edge
     * @param y     the row; any value, rows outside the buffer are not written
     * @param text  the text to write; must not be {@code null}
     * @param style the style of every written cell; must not be {@code null}
     * @return {@code x + TextWidth.of(text)}, the column after the text whether or not it was
     *         clipped
     * @throws NullPointerException if {@code text} or {@code style} is {@code null}
     * @throws ArithmeticException  if the returned column would overflow an {@code int}; nothing
     *                              is written in that case
     * @see TextWidth#of(CharSequence)
     */
    public int putString(final int x, final int y, @NotNull final String text, @NotNull final Style style) {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(style, "style");
        final List<String> clusters = TextWidth.clusters(text);
        long total = 0;
        for (final String cluster : clusters) {
            total += TextWidth.clusterWidth(cluster);
        }
        final int end = Math.toIntExact(x + total);
        if (y < 0 || y >= this.height) {
            return end;
        }
        long column = x;
        for (final String cluster : clusters) {
            final int clusterWidth = TextWidth.clusterWidth(cluster);
            if (clusterWidth == 0) {
                continue;
            }
            if (column >= this.width) {
                break;
            }
            placeClipped(column, y, new Cell(cluster, style));
            column += clusterWidth;
        }
        return end;
    }

    /**
     * Fills a rectangle with copies of one cell.
     *
     * <p>The rectangle is clipped to the buffer; a rectangle entirely outside it changes nothing.
     * Every cell inside is written with {@link #set(int, int, Cell)}, so a wide character cut by
     * the rectangle's edge is replaced by a space.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer buffer = new ScreenBuffer(40, 10);
     * buffer.fill(0, 0, 40, 10, new Cell(" ", Theme.dark().baseStyle())); // paint background
     * buffer.fill(0, 9, 40, 1, Cell.of(0x2500, Style.DEFAULT));          // horizontal rule
     * }</pre>
     *
     * @param x      the left column; may be negative
     * @param y      the top row; may be negative
     * @param width  the number of columns; must not be negative
     * @param height the number of rows; must not be negative
     * @param cell   the cell to write; must not be {@code null}, a continuation or wide
     * @throws NullPointerException     if {@code cell} is {@code null}
     * @throws IllegalArgumentException if {@code width} or {@code height} is negative, or
     *                                  {@code cell} is a continuation or has width 2
     */
    public void fill(final int x, final int y, @Range(from = 0, to = Integer.MAX_VALUE) final int width,
                     @Range(from = 0, to = Integer.MAX_VALUE) final int height, @NotNull final Cell cell) {
        Objects.requireNonNull(cell, "cell");
        checkRegionSize(width, height);
        if (cell.isContinuation()) {
            throw new IllegalArgumentException("cannot fill with a continuation cell");
        }
        if (cell.width() == 2) {
            throw new IllegalArgumentException("cannot fill with a width-2 cell");
        }
        final int left = clipStart(x);
        final int right = clipEnd(x, width, this.width);
        final int top = clipStart(y);
        final int bottom = clipEnd(y, height, this.height);
        for (int row = top; row < bottom; row++) {
            for (int column = left; column < right; column++) {
                set(column, row, cell);
            }
        }
    }

    /**
     * Replaces the style of every character that overlaps a rectangle, keeping the text.
     *
     * <p>The rectangle is clipped to the buffer. In each row, every head cell whose columns
     * intersect the clipped rectangle gets {@code styler.apply(oldStyle)} as its new style, and a
     * wide character's continuation gets the same style. {@code styler} is called exactly once
     * per affected character, also for a wide character whose left half lies outside the
     * rectangle, and never for an empty rectangle.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer buffer = new ScreenBuffer(20, 3);
     * buffer.putString(0, 1, "selected row", Style.DEFAULT);
     * buffer.restyle(0, 1, 20, 1, style -> style.withReverse(true));
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>If {@code styler} throws, the exception propagates; characters already visited keep their
     * new style and every wide pair remains consistent.</p>
     *
     * @param x      the left column; may be negative
     * @param y      the top row; may be negative
     * @param width  the number of columns; must not be negative
     * @param height the number of rows; must not be negative
     * @param styler maps each affected character's current style to its new style; must not be
     *               {@code null} and must not return {@code null}
     * @throws NullPointerException     if {@code styler} is {@code null} or returns {@code null}
     * @throws IllegalArgumentException if {@code width} or {@code height} is negative
     */
    public void restyle(final int x, final int y, @Range(from = 0, to = Integer.MAX_VALUE) final int width,
                        @Range(from = 0, to = Integer.MAX_VALUE) final int height,
                        @NotNull final UnaryOperator<Style> styler) {
        Objects.requireNonNull(styler, "styler");
        checkRegionSize(width, height);
        final int left = clipStart(x);
        final int right = clipEnd(x, width, this.width);
        final int top = clipStart(y);
        final int bottom = clipEnd(y, height, this.height);
        if (left >= right) {
            return;
        }
        for (int rowIndex = top; rowIndex < bottom; rowIndex++) {
            final Cell[] row = this.rows[rowIndex];
            int column = row[left].isContinuation() ? left - 1 : left;
            while (column < right) {
                final Cell head = row[column];
                final Style style = Objects.requireNonNull(styler.apply(head.style()), "styler result");
                row[column] = head.withStyle(style);
                if (head.width() == 2) {
                    row[column + 1] = Cell.continuation(style);
                    column += 2;
                } else {
                    column++;
                }
            }
        }
    }

    /**
     * Copies a frame into this buffer with the frame's top-left corner at {@code (x, y)}.
     *
     * <p>The frame is clipped to the buffer with the same rules as
     * {@link #putString(int, int, String, Style)}: a wide character cut by the left or right edge
     * becomes a space in its own style. If the frame shows a cursor and the translated cursor lies
     * inside this buffer, it becomes this buffer's cursor; otherwise this buffer's cursor is left
     * unchanged.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer child = new ScreenBuffer(10, 1);
     * child.putString(0, 0, "child", Style.DEFAULT);
     * child.setCursor(new Position(5, 0));
     *
     * ScreenBuffer parent = new ScreenBuffer(40, 10);
     * parent.draw(4, 2, child.toFrame()); // cursor now at (9, 2)
     * }</pre>
     *
     * @param x     the column of the frame's left edge; may be negative
     * @param y     the row of the frame's top edge; may be negative
     * @param frame the frame to copy; must not be {@code null}
     * @throws NullPointerException if {@code frame} is {@code null}
     */
    public void draw(final int x, final int y, @NotNull final Frame frame) {
        Objects.requireNonNull(frame, "frame");
        for (int frameY = 0; frameY < frame.height(); frameY++) {
            final long targetY = (long) y + frameY;
            if (targetY < 0 || targetY >= this.height) {
                continue;
            }
            for (int frameX = 0; frameX < frame.width(); frameX++) {
                final Cell cell = frame.cell(frameX, frameY);
                if (cell.isContinuation()) {
                    continue;
                }
                final long targetX = (long) x + frameX;
                if (targetX >= this.width) {
                    break;
                }
                placeClipped(targetX, (int) targetY, cell);
            }
        }
        if (frame.cursor().isPresent()) {
            final Position position = frame.cursor().get();
            final long cursorX = (long) x + position.x();
            final long cursorY = (long) y + position.y();
            if (cursorX >= 0 && cursorX < this.width && cursorY >= 0 && cursorY < this.height) {
                this.cursor = Optional.of(new Position((int) cursorX, (int) cursorY));
            }
        }
    }

    /**
     * Resets every cell to {@link Cell#BLANK} and hides the cursor.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer buffer = new ScreenBuffer(80, 24);
     * buffer.clear(); // start the next frame from scratch
     * }</pre>
     */
    public void clear() {
        for (final Cell[] row : this.rows) {
            Arrays.fill(row, Cell.BLANK);
        }
        this.cursor = Optional.empty();
    }

    /**
     * Returns the text cursor, if one is shown.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * new ScreenBuffer(10, 1).cursor().isEmpty(); // true
     * }</pre>
     *
     * @return the cursor location, or an empty optional; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    public Optional<Position> cursor() {
        return this.cursor;
    }

    /**
     * Shows the text cursor at the given cell.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer buffer = new ScreenBuffer(20, 1);
     * int end = buffer.putString(0, 0, "> ", Style.DEFAULT);
     * buffer.setCursor(new Position(end, 0));
     * }</pre>
     *
     * @param position the cursor location; must not be {@code null}
     * @throws NullPointerException     if {@code position} is {@code null}
     * @throws IllegalArgumentException if {@code position} lies outside the buffer
     */
    public void setCursor(@NotNull final Position position) {
        Objects.requireNonNull(position, "position");
        if (position.x() >= this.width || position.y() >= this.height) {
            throw new IllegalArgumentException(
                    "cursor " + position + " outside buffer of size " + this.width + "x" + this.height);
        }
        this.cursor = Optional.of(position);
    }

    /**
     * Hides the text cursor.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer buffer = new ScreenBuffer(20, 1);
     * buffer.setCursor(new Position(0, 0));
     * buffer.hideCursor(); // cursor() is now empty
     * }</pre>
     */
    public void hideCursor() {
        this.cursor = Optional.empty();
    }

    /**
     * Returns an immutable snapshot of the current cells and cursor.
     *
     * <p>The grid is copied, so drawing into this buffer afterwards never changes the returned
     * frame.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * ScreenBuffer buffer = new ScreenBuffer(10, 1);
     * Frame before = buffer.toFrame();
     * buffer.putString(0, 0, "changed", Style.DEFAULT);
     * Frame after = buffer.toFrame();
     * Diff diff = Diff.between(before, after); // seven changed cells
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Allocates one array per row; proportional to {@code width * height}.</p>
     *
     * @return a new frame; never {@code null}
     */
    @Contract(value = "-> new", pure = true)
    @NotNull
    public Frame toFrame() {
        final Cell[][] copy = new Cell[this.height][];
        for (int row = 0; row < this.height; row++) {
            copy[row] = this.rows[row].clone();
        }
        return new Frame(this.width, this.height, copy, this.cursor);
    }

    /**
     * Writes a head at a possibly out-of-range column, applying the clipping rules shared by
     * {@code putString} and {@code draw}. The caller has already handled rows outside the buffer
     * and columns at or beyond the right edge.
     *
     * <p>The column is a {@code long} because callers compute it as an offset plus a position
     * and must not wrap around before the clipping decision. A cell that lies entirely left of
     * the buffer is dropped; a wide cell cut by the left or right edge becomes a space in its own
     * style, so the grid invariants of {@link Frame} still hold. A zero-width buffer writes
     * nothing.</p>
     *
     * @param column the column of the cell's left edge; below {@link #width} but possibly
     *               negative
     * @param row    the row, {@code 0 <= row < height}
     * @param cell   the head cell to write; must not be {@code null} or a continuation
     */
    private void placeClipped(final long column, @Range(from = 0, to = Integer.MAX_VALUE) final int row,
                              @NotNull final Cell cell) {
        if (this.width == 0) {
            return;
        }
        final int cellWidth = cell.width();
        if (column + cellWidth <= 0) {
            return;
        }
        if (column < 0) {
            set(0, row, new Cell(" ", cell.style()));
        } else if (column + cellWidth > this.width) {
            set((int) column, row, new Cell(" ", cell.style()));
        } else {
            set((int) column, row, cell);
        }
    }

    /**
     * Rejects a negative rectangle size.
     *
     * <p>The region operations clip their position silently but treat a negative size as a
     * programming error, because no clipping rule gives it a meaning.</p>
     *
     * @param width  the number of columns of the rectangle; any value
     * @param height the number of rows of the rectangle; any value
     * @throws IllegalArgumentException if {@code width} or {@code height} is negative
     */
    private static void checkRegionSize(final int width, final int height) {
        if (width < 0) {
            throw new IllegalArgumentException("width must not be negative: " + width);
        }
        if (height < 0) {
            throw new IllegalArgumentException("height must not be negative: " + height);
        }
    }

    /**
     * Clips the start coordinate of a range to the buffer's lower edge.
     *
     * @param start the first column or row of the range; may be negative
     * @return {@code start}, or {@code 0} if {@code start} is negative
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    private static int clipStart(final int start) {
        return Math.max(0, start);
    }

    /**
     * Clips the exclusive end coordinate of a range to {@code [0, limit]}.
     *
     * <p>The end is computed in {@code long} arithmetic so that a range starting near
     * {@link Integer#MAX_VALUE} with a large size clips to {@code limit} instead of wrapping to a
     * negative end.</p>
     *
     * @param start the first column or row of the range; may be negative
     * @param size  the length of the range; not negative
     * @param limit the buffer's width or height; not negative
     * @return {@code start + size} clamped to {@code 0..limit}
     */
    @Contract(pure = true)
    @Range(from = 0, to = Integer.MAX_VALUE)
    private static int clipEnd(
            final int start,
            @Range(from = 0, to = Integer.MAX_VALUE) final int size,
            @Range(from = 0, to = Integer.MAX_VALUE) final int limit) {
        return (int) Math.max(0L, Math.min(limit, (long) start + size));
    }
}

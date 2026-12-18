package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Encodes a {@link Diff} into the bytes an xterm-compatible terminal needs to apply it.
 *
 * <p>The encoder is stateless across calls: each encoding assumes nothing about the terminal's
 * current colors, attributes or cursor position. Output therefore stays correct even if
 * something else wrote to the terminal between two frames, at the cost of one cursor move and one
 * style sequence at the start of each diff.</p>
 *
 * <p>In the descriptions below {@code ESC} stands for the byte {@code 0x1B}.</p>
 *
 * <h2>Output Structure</h2>
 * <ol>
 *   <li>An empty diff produces no bytes at all.</li>
 *   <li>The cursor is hidden ({@code ESC[?25l}) so it does not flicker across the screen while
 *       cells are written.</li>
 *   <li>If the diff clears the screen: {@code ESC[0m} then {@code ESC[2J}. The reset comes first
 *       because terminals erase with the current background color.</li>
 *   <li>Each change: a cursor movement if the cursor is not already there ({@code ESC[nC} on the
 *       same row to the right, otherwise the 1-based, row-first {@code ESC[row;colH}), a style
 *       sequence if the style differs from the previously written one, then the symbol as
 *       UTF-8.</li>
 *   <li>{@code ESC[0m} if at least one cell was written and the last written style is not
 *       {@link Style#DEFAULT}.</li>
 *   <li>If the diff has a cursor: {@code ESC[row;colH} and {@code ESC[?25h}. Without one, the
 *       cursor stays hidden.</li>
 * </ol>
 *
 * <h2>Style Encoding</h2>
 * <p>A style is always written from a full reset, {@code ESC[0;...m} with {@code 1} bold,
 * {@code 2} dim, {@code 3} italic, {@code 4} underline, {@code 7} reverse and {@code 9}
 * strikethrough, because terminals switch bold and dim off with one shared code. Non-default
 * colors follow as separate sequences - foreground first, then background - so that no single
 * sequence exceeds the 16 parameters some terminals accept:</p>
 * <ul>
 *   <li>indexed {@code 0..7}: {@code 30+i} / {@code 40+i};</li>
 *   <li>indexed {@code 8..15}: {@code 90+(i-8)} / {@code 100+(i-8)};</li>
 *   <li>indexed {@code 16..255}: {@code 38;5;i} / {@code 48;5;i};</li>
 *   <li>RGB: {@code 38;2;r;g;b} / {@code 48;2;r;g;b}.</li>
 * </ul>
 *
 * <h2>Cursor Tracking</h2>
 * <p>Within one encoding the encoder tracks where the terminal cursor is after each symbol. It
 * forgets the position after writing into the last column, where terminals defer the line wrap,
 * and after a symbol made of several code points, whose width terminals disagree on. The next
 * change is then addressed absolutely, so a width mismatch cannot shift later cells.</p>
 *
 * <h2>Performance Notes</h2>
 * <p>The whole diff is built in memory and handed to the stream in one {@code write} call, so a
 * frame reaches the terminal in as few system calls as the stream allows.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; {@link #encode(Diff)} may be called from any thread.
 * {@link #write(Diff, OutputStream)} is as thread-safe as the stream it writes to.</p>
 *
 * <h2>Putting It Together - A Realistic Example</h2>
 * <pre>{@code
 * ScreenBuffer buffer = new ScreenBuffer(30, 2);
 * buffer.putString(0, 0, "Status:", Style.DEFAULT.withBold(true));
 * buffer.putString(8, 0, "ok", Style.DEFAULT.withForeground(Theme.dark().success()));
 * Frame first = buffer.toFrame();
 * AnsiWriter.write(Diff.full(first), System.out);
 *
 * buffer.putString(8, 0, "failed", Style.DEFAULT.withForeground(Theme.dark().error()));
 * AnsiWriter.write(Diff.between(first, buffer.toFrame()), System.out);
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Diff
 * @since 0.1.0
 */
public final class AnsiWriter {

    /**
     * The Control Sequence Introducer, {@code ESC [}, that starts every sequence this class emits.
     *
     * <p>All sequences of this class are xterm-compatible sequences as listed by the
     * xterm-256color terminfo entry ({@code civis}, {@code cnorm}, {@code sgr0}, {@code clear},
     * {@code cup}, {@code cuf}) and console_codes(4).</p>
     */
    @NotNull
    private static final String CSI = "\u001B[";

    /**
     * Hides the text cursor ({@code civis}); emitted first so the cursor does not flicker across
     * the screen while cells are written.
     */
    @NotNull
    private static final String HIDE_CURSOR = CSI + "?25l";

    /**
     * Shows the text cursor ({@code cnorm}); emitted last, and only when the diff has a cursor.
     */
    @NotNull
    private static final String SHOW_CURSOR = CSI + "?25h";

    /**
     * Resets colors and attributes to the terminal defaults ({@code sgr0}).
     */
    @NotNull
    private static final String RESET = CSI + "0m";

    /**
     * Erases the whole display with the current background color ({@code ED 2}, the erase part
     * of {@code clear}); therefore always preceded by {@link #RESET}.
     */
    @NotNull
    private static final String ERASE_DISPLAY = CSI + "2J";

    /**
     * Prevents instantiation; {@code AnsiWriter} only has static methods.
     */
    private AnsiWriter() {
    }

    /**
     * Encodes a diff into terminal bytes.
     *
     * <p>See the class documentation for the exact structure of the output. The result is UTF-8.
     * Cell symbols are validated when a {@link Cell} is created, so the only control characters
     * in the output are those of the escape sequences the encoder itself emits.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * byte[] bytes = AnsiWriter.encode(Diff.full(Frame.blank(2, 1)));
     * // bytes spell ESC[?25l ESC[0m ESC[2J (without the spaces)
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>Allocates one builder, the intermediate string and the result array; linear in the
     * number of changes.</p>
     *
     * @param diff the diff to encode; must not be {@code null}
     * @return the bytes to send; a zero-length array if {@link Diff#isEmpty()}; never
     *         {@code null}
     * @throws NullPointerException if {@code diff} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public static byte[] encode(@NotNull final Diff diff) {
        Objects.requireNonNull(diff, "diff");
        if (diff.isEmpty()) {
            return new byte[0];
        }
        final StringBuilder out = new StringBuilder(16 + diff.changes().size() * 4);
        out.append(HIDE_CURSOR);
        // null means the terminal's current style is unknown.
        Style trackedStyle = null;
        if (diff.clearScreen()) {
            out.append(RESET).append(ERASE_DISPLAY);
            trackedStyle = Style.DEFAULT;
        }
        boolean cursorKnown = false;
        int cursorX = 0;
        int cursorY = 0;
        for (final Diff.Change change : diff.changes()) {
            final int x = change.x();
            final int y = change.y();
            final Cell cell = change.cell();
            if (!(cursorKnown && cursorX == x && cursorY == y)) {
                if (cursorKnown && cursorY == y && x > cursorX) {
                    out.append(CSI).append(x - cursorX).append('C');
                } else {
                    appendCursorPosition(out, x, y);
                }
            }
            if (!cell.style().equals(trackedStyle)) {
                appendStyle(out, cell.style());
                trackedStyle = cell.style();
            }
            final String symbol = cell.symbol();
            out.append(symbol);
            final int nextX = x + cell.width();
            cursorKnown = nextX < diff.width() && symbol.codePointCount(0, symbol.length()) == 1;
            cursorX = nextX;
            cursorY = y;
        }
        if (!diff.changes().isEmpty() && !Style.DEFAULT.equals(trackedStyle)) {
            out.append(RESET);
        }
        if (diff.cursor().isPresent()) {
            final Position cursor = diff.cursor().get();
            appendCursorPosition(out, cursor.x(), cursor.y());
            out.append(SHOW_CURSOR);
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Encodes a diff and writes it to a stream in a single {@code write} call, then flushes.
     *
     * <p>An empty diff does not touch the stream: no write and no flush.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Frame previous = Frame.blank(20, 1);
     * ScreenBuffer buffer = new ScreenBuffer(20, 1);
     * buffer.putString(0, 0, "hello", Style.DEFAULT);
     * AnsiWriter.write(Diff.between(previous, buffer.toFrame()), System.out);
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>If the stream throws, the exception propagates unchanged. The terminal may then show
     * any part of the diff, so the caller must treat its content as unknown and send
     * {@link Diff#full(Frame)} next.</p>
     *
     * @param diff the diff to write; must not be {@code null}
     * @param out  the stream connected to the terminal; must not be {@code null}; not closed
     * @throws NullPointerException if {@code diff} or {@code out} is {@code null}
     * @throws IOException          if writing or flushing fails
     */
    @Blocking
    public static void write(@NotNull final Diff diff, @NotNull final OutputStream out)
            throws IOException {
        Objects.requireNonNull(diff, "diff");
        Objects.requireNonNull(out, "out");
        if (diff.isEmpty()) {
            return;
        }
        out.write(encode(diff));
        out.flush();
    }

    /**
     * Appends an absolute cursor movement ({@code cup}) to a cell.
     *
     * <p>The terminal addresses rows first and counts from 1, while the render model uses
     * zero-based {@code (x, y)}; this method is the one place where the two meet.</p>
     *
     * @param out the builder to append to; must not be {@code null}
     * @param x   the zero-based target column
     * @param y   the zero-based target row
     */
    private static void appendCursorPosition(@NotNull final StringBuilder out,
                                             @Range(from = 0, to = Integer.MAX_VALUE) final int x,
                                             @Range(from = 0, to = Integer.MAX_VALUE) final int y) {
        out.append(CSI).append(y + 1).append(';').append(x + 1).append('H');
    }

    /**
     * Appends the sequences that set a complete style, starting from a full reset.
     *
     * <p>The attribute sequence always begins with {@code 0} because terminals switch bold and dim
     * off with one shared code, so turning single attributes off would be unreliable. The colors
     * follow as separate sequences, which keeps every sequence within the 16 parameters some
     * terminals accept.</p>
     *
     * @param out   the builder to append to; must not be {@code null}
     * @param style the style to set; must not be {@code null}
     */
    private static void appendStyle(@NotNull final StringBuilder out, @NotNull final Style style) {
        out.append(CSI).append('0');
        if (style.bold()) {
            out.append(";1");
        }
        if (style.dim()) {
            out.append(";2");
        }
        if (style.italic()) {
            out.append(";3");
        }
        if (style.underline()) {
            out.append(";4");
        }
        if (style.reverse()) {
            out.append(";7");
        }
        if (style.strikethrough()) {
            out.append(";9");
        }
        out.append('m');
        appendColor(out, style.foreground(), 30, 90, 38);
        appendColor(out, style.background(), 40, 100, 48);
    }

    /**
     * Appends the sequence that sets one color, or nothing for {@link Color#DEFAULT}.
     *
     * <p>Foreground and background differ only in their parameter numbers, so both are encoded
     * by this one method. The default color needs no sequence because {@link #appendStyle} has
     * just reset both colors. Indexed colors below 16 use the short classic and bright codes
     * that every terminal understands; all others use the extended {@code 5} (indexed) or
     * {@code 2} (RGB) forms.</p>
     *
     * @param out          the builder to append to; must not be {@code null}
     * @param color        the color to set; must not be {@code null}
     * @param standardBase the code of indexed color 0: {@code 30} for the foreground, {@code 40}
     *                     for the background
     * @param brightBase   the code of indexed color 8: {@code 90} for the foreground,
     *                     {@code 100} for the background
     * @param extendedCode the code that introduces an extended color: {@code 38} for the
     *                     foreground, {@code 48} for the background
     */
    private static void appendColor(@NotNull final StringBuilder out, @NotNull final Color color,
                                    final int standardBase, final int brightBase, final int extendedCode) {
        switch (color) {
            case Color.Default ignored -> {
            }
            case Color.Indexed(int index) when index < 8 ->
                    out.append(CSI).append(standardBase + index).append('m');
            case Color.Indexed(int index) when index < 16 ->
                    out.append(CSI).append(brightBase + index - 8).append('m');
            case Color.Indexed(int index) ->
                    out.append(CSI).append(extendedCode).append(";5;").append(index).append('m');
            case Color.Rgb(int red, int green, int blue) ->
                    out.append(CSI).append(extendedCode).append(";2;").append(red).append(';')
                            .append(green).append(';').append(blue).append('m');
        }
    }
}

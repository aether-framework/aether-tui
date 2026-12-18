package de.splatgames.aether.tui.render;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Range;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for AnsiWriter: the exact byte output for every part of the encoding (clearing, cursor
 * movement and tracking, style and color sequences, the trailing reset, the final cursor) and the
 * stream behavior of write.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class AnsiWriterTest {

    @NotNull
    private static final String ESC = "\u001B";
    @NotNull
    private static final String HIDE = ESC + "[?25l";
    @NotNull
    private static final String SHOW = ESC + "[?25h";
    @NotNull
    private static final String RESET = ESC + "[0m";
    @NotNull
    private static final String KAN = "\u6F22";
    @NotNull
    private static final Style RED = Style.DEFAULT.withForeground(Color.indexed(1));
    @NotNull
    private static final Style GREEN = Style.DEFAULT.withForeground(Color.indexed(2));

    @Contract(value = "_, _, _, _ -> new", pure = true)
    @NotNull
    private static Diff.Change change(@Range(from = 0, to = Integer.MAX_VALUE) final int x,
                                      @Range(from = 0, to = Integer.MAX_VALUE) final int y,
                                      @NotNull final String symbol, @NotNull final Style style) {
        return new Diff.Change(x, y, new Cell(symbol, style));
    }

    @Contract(value = "_, _, _ -> new", pure = true)
    @NotNull
    private static Diff diff(@Range(from = 0, to = Integer.MAX_VALUE) final int width,
                             @Range(from = 0, to = Integer.MAX_VALUE) final int height,
                             @NotNull final Diff.Change... changes) {
        return new Diff(width, height, false, List.of(changes), Optional.empty(), false);
    }

    @Contract(pure = true)
    @NotNull
    private static String encode(@NotNull final Diff diff) {
        return new String(AnsiWriter.encode(diff), StandardCharsets.UTF_8);
    }

    @Test
    void emptyDiffEncodesToZeroBytes() {
        Frame frame = Frame.blank(3, 1);
        assertEquals(0, AnsiWriter.encode(Diff.between(frame, frame)).length);
        assertEquals(0, AnsiWriter.encode(diff(3, 1)).length);
    }

    @Test
    void fullBlankFrame() {
        assertEquals(ESC + "[?25l" + ESC + "[0m" + ESC + "[2J", encode(Diff.full(Frame.blank(2, 1))));
        assertEquals(ESC + "[?25l" + ESC + "[0m" + ESC + "[2J", encode(Diff.full(Frame.blank(0, 0))));
    }

    @Test
    void resetPrecedesEraseDisplay() {
        ScreenBuffer buffer = new ScreenBuffer(3, 1);
        buffer.set(1, 0, new Cell("x", Style.DEFAULT.withBackground(Color.indexed(1))));
        assertEquals(HIDE + ESC + "[0m" + ESC + "[2J" + ESC + "[1;2H" + ESC + "[0m" + ESC + "[41m" + "x" + RESET,
                encode(Diff.full(buffer.toFrame())));
    }

    @Test
    void firstChangeUsesCupAndReset() {
        ScreenBuffer buffer = new ScreenBuffer(3, 1);
        buffer.putString(0, 0, "ab", Style.DEFAULT);
        assertEquals(ESC + "[?25l" + ESC + "[1;1H" + ESC + "[0m" + "ab",
                encode(Diff.between(Frame.blank(3, 1), buffer.toFrame())));
    }

    @Test
    void fullWithDefaultStyledCellsNeedsNoStyleSequence() {
        ScreenBuffer buffer = new ScreenBuffer(3, 1);
        buffer.putString(1, 0, "ab", Style.DEFAULT);
        assertEquals(HIDE + ESC + "[0m" + ESC + "[2J" + ESC + "[1;2H" + "ab", encode(Diff.full(buffer.toFrame())));
    }

    @Test
    void adjacentChangesNeedNoMovement() {
        assertEquals(HIDE + ESC + "[1;2H" + ESC + "[0m" + "abc",
                encode(diff(5, 1, change(1, 0, "a", Style.DEFAULT), change(2, 0, "b", Style.DEFAULT),
                        change(3, 0, "c", Style.DEFAULT))));
    }

    @Test
    void gapOnSameRowUsesCuf() {
        assertEquals(HIDE + ESC + "[1;2H" + ESC + "[0m" + "a" + ESC + "[3C" + "b",
                encode(diff(10, 1, change(1, 0, "a", Style.DEFAULT), change(5, 0, "b", Style.DEFAULT))));
    }

    @Test
    void nextRowUsesCup() {
        assertEquals(HIDE + ESC + "[1;2H" + ESC + "[0m" + "a" + ESC + "[2;1H" + "b",
                encode(diff(5, 2, change(1, 0, "a", Style.DEFAULT), change(0, 1, "b", Style.DEFAULT))));
        assertEquals(HIDE + ESC + "[3;5H" + ESC + "[0m" + "z",
                encode(diff(5, 3, change(4, 2, "z", Style.DEFAULT))));
    }

    @Test
    void lastColumnForcesCupAfterward() {
        assertEquals(HIDE + ESC + "[1;3H" + ESC + "[0m" + "a" + ESC + "[2;1H" + "b",
                encode(diff(3, 2, change(2, 0, "a", Style.DEFAULT), change(0, 1, "b", Style.DEFAULT))));
        assertEquals(HIDE + ESC + "[1;3H" + ESC + "[0m" + KAN + ESC + "[2;1H" + "b",
                encode(diff(4, 2, change(2, 0, KAN, Style.DEFAULT), change(0, 1, "b", Style.DEFAULT))));
    }

    @Test
    void multiCodePointClusterForcesCup() {
        String flag = "\uD83C\uDDE9\uD83C\uDDEA";
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + flag + ESC + "[1;3H" + "x",
                encode(diff(10, 1, change(0, 0, flag, Style.DEFAULT), change(2, 0, "x", Style.DEFAULT))));
        String heart = "\u2764\uFE0F";
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + heart + ESC + "[1;2H" + "y",
                encode(diff(10, 1, change(0, 0, heart, Style.DEFAULT), change(1, 0, "y", Style.DEFAULT))));
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + "e\u0301" + ESC + "[1;2H" + "y",
                encode(diff(10, 1, change(0, 0, "e\u0301", Style.DEFAULT), change(1, 0, "y", Style.DEFAULT))));
    }

    @Test
    void supplementarySingleCodePointKeepsTracking() {
        String grin = "\uD83D\uDE00";
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + grin + "x",
                encode(diff(10, 1, change(0, 0, grin, Style.DEFAULT), change(2, 0, "x", Style.DEFAULT))));
    }

    @Test
    void wideCellAdvancesTwo() {
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + KAN + "a",
                encode(diff(10, 1, change(0, 0, KAN, Style.DEFAULT), change(2, 0, "a", Style.DEFAULT))));
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + KAN + ESC + "[1C" + "a",
                encode(diff(10, 1, change(0, 0, KAN, Style.DEFAULT), change(3, 0, "a", Style.DEFAULT))));
    }

    @Test
    void styleEmittedOnlyOnChange() {
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + ESC + "[31m" + "ab"
                        + ESC + "[0m" + ESC + "[32m" + "c"
                        + ESC + "[0m" + ESC + "[31m" + "d" + RESET,
                encode(diff(5, 1, change(0, 0, "a", RED), change(1, 0, "b", RED), change(2, 0, "c", GREEN),
                        change(3, 0, "d", RED))));
    }

    @Test
    void attributesInOrder() {
        Style all = Style.DEFAULT.withStrikethrough(true).withReverse(true).withUnderline(true).withItalic(true)
                .withDim(true).withBold(true);
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0;1;2;3;4;7;9m" + "x" + RESET,
                encode(diff(2, 1, change(0, 0, "x", all))));
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0;2;7m" + "x" + RESET,
                encode(diff(2, 1, change(0, 0, "x", Style.DEFAULT.withDim(true).withReverse(true)))));
    }

    @Test
    void indexedColorMapping() {
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + ESC + "[30m" + ESC + "[40m" + "x" + RESET,
                encode(diff(2, 1, change(0, 0, "x", Style.of(Color.indexed(0), Color.indexed(0))))));
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + ESC + "[37m" + ESC + "[47m" + "x" + RESET,
                encode(diff(2, 1, change(0, 0, "x", Style.of(Color.indexed(7), Color.indexed(7))))));
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + ESC + "[90m" + ESC + "[100m" + "x" + RESET,
                encode(diff(2, 1, change(0, 0, "x", Style.of(Color.indexed(8), Color.indexed(8))))));
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + ESC + "[97m" + ESC + "[107m" + "x" + RESET,
                encode(diff(2, 1, change(0, 0, "x", Style.of(Color.indexed(15), Color.indexed(15))))));
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + ESC + "[38;5;16m" + ESC + "[48;5;16m" + "x" + RESET,
                encode(diff(2, 1, change(0, 0, "x", Style.of(Color.indexed(16), Color.indexed(16))))));
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + ESC + "[38;5;255m" + ESC + "[48;5;255m" + "x" + RESET,
                encode(diff(2, 1, change(0, 0, "x", Style.of(Color.indexed(255), Color.indexed(255))))));
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + ESC + "[44m" + "x" + RESET,
                encode(diff(2, 1, change(0, 0, "x", Style.of(Color.DEFAULT, Color.indexed(4))))));
    }

    @Test
    void rgbColors() {
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + ESC + "[38;2;1;2;3m" + ESC + "[48;2;255;0;128m" + "x" + RESET,
                encode(diff(2, 1, change(0, 0, "x", Style.of(Color.rgb(1, 2, 3), Color.rgb(255, 0, 128))))));
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + ESC + "[38;2;0;0;0m" + "x" + RESET,
                encode(diff(2, 1, change(0, 0, "x", Style.of(Color.rgb(0, 0, 0), Color.DEFAULT)))));
    }

    @Test
    void fullStyleSplitsIntoThreeSequences() {
        Style style = new Style(Color.rgb(255, 255, 255), Color.rgb(10, 20, 30), true, true, true, true, true, true);
        String encoded = encode(diff(2, 1, change(0, 0, "x", style)));
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0;1;2;3;4;7;9m" + ESC + "[38;2;255;255;255m"
                + ESC + "[48;2;10;20;30m" + "x" + RESET, encoded);

        Matcher sgr = Pattern.compile(ESC + "\\[([0-9;]*)m").matcher(encoded);
        List<Integer> parameterCounts = new ArrayList<>();
        while (sgr.find()) {
            parameterCounts.add(sgr.group(1).split(";", -1).length);
        }
        assertEquals(List.of(7, 5, 5, 1), parameterCounts);
        assertTrue(parameterCounts.stream().allMatch(count -> count <= 16));
    }

    @Test
    void trailingResetOnlyWhenStyleNotDefault() {
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + ESC + "[31m" + "a" + ESC + "[0m" + "b",
                encode(diff(3, 1, change(0, 0, "a", RED), change(1, 0, "b", Style.DEFAULT))));
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + "a" + ESC + "[0m" + ESC + "[31m" + "b" + RESET,
                encode(diff(3, 1, change(0, 0, "a", Style.DEFAULT), change(1, 0, "b", RED))));
        assertEquals(HIDE + ESC + "[1;3H" + SHOW,
                encode(new Diff(3, 1, false, List.of(), Optional.of(new Position(2, 0)), true)));
    }

    @Test
    void cursorShownAtEnd() {
        Diff diff = new Diff(5, 3, false, List.of(change(0, 0, "a", RED)), Optional.of(new Position(4, 2)), false);
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + ESC + "[31m" + "a" + RESET + ESC + "[3;5H" + SHOW,
                encode(diff));
    }

    @Test
    void cursorAbsentStaysHidden() {
        Diff diff = new Diff(5, 3, false, List.of(change(0, 0, "a", Style.DEFAULT)), Optional.empty(), true);
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + "a", encode(diff));
    }

    @Test
    void cursorOnlyChange() {
        Frame hidden = Frame.blank(3, 1);
        Frame shown = hidden.withCursor(new Position(2, 0));
        assertEquals(ESC + "[?25l" + ESC + "[1;3H" + ESC + "[?25h", encode(Diff.between(hidden, shown)));
        assertEquals(ESC + "[?25l", encode(Diff.between(shown, hidden)));
    }

    @Test
    void utf8EncodingOfWideAndSupplementary() {
        byte[] bytes = AnsiWriter.encode(diff(5, 1, change(0, 0, KAN, Style.DEFAULT),
                change(2, 0, "\uD83D\uDE00", Style.DEFAULT)));
        assertArrayEquals(new byte[] {
                0x1B, '[', '?', '2', '5', 'l',
                0x1B, '[', '1', ';', '1', 'H',
                0x1B, '[', '0', 'm',
                (byte) 0xE6, (byte) 0xBC, (byte) 0xA2,
                (byte) 0xF0, (byte) 0x9F, (byte) 0x98, (byte) 0x80
        }, bytes);
    }

    @Test
    void controlCharactersInTextNeverReachOutput() {
        ScreenBuffer buffer = new ScreenBuffer(10, 1);
        buffer.putString(0, 0, "a\tb\u001B[31m\uD800", Style.DEFAULT);
        String encoded = encode(Diff.between(Frame.blank(10, 1), buffer.toFrame()));
        assertEquals(HIDE + ESC + "[1;1H" + ESC + "[0m" + "a\uFFFDb\uFFFD[31m\uFFFD", encoded);
    }

    @Test
    void writeEmptyDiffTouchesNothing() throws IOException {
        RecordingStream out = new RecordingStream();
        Frame frame = Frame.blank(3, 1);
        AnsiWriter.write(Diff.between(frame, frame), out);
        assertEquals(List.of(), out.events);
    }

    @Test
    void writeIsSingleWriteThenFlush() throws IOException {
        RecordingStream out = new RecordingStream();
        Diff diff = Diff.full(Frame.blank(2, 1));
        AnsiWriter.write(diff, out);
        assertEquals(List.of("write(byte[])", "flush"), out.events);
        assertEquals(ESC + "[?25l" + ESC + "[0m" + ESC + "[2J", out.bytes.toString(StandardCharsets.UTF_8));
    }

    @Test
    void writePropagatesIOException() {
        IOException failure = new IOException("disconnected");
        OutputStream broken = new OutputStream() {
            @Override
            public void write(final int b) throws IOException {
                throw failure;
            }

            @Override
            public void write(@NotNull final byte[] b) throws IOException {
                throw failure;
            }
        };
        IOException thrown = assertThrows(IOException.class,
                () -> AnsiWriter.write(Diff.full(Frame.blank(1, 1)), broken));
        assertSame(failure, thrown);
    }

    @Test
    void nullsRejected() {
        assertThrows(NullPointerException.class, () -> AnsiWriter.encode(null));
        assertThrows(NullPointerException.class, () -> AnsiWriter.write(null, new ByteArrayOutputStream()));
        assertThrows(NullPointerException.class, () -> AnsiWriter.write(Diff.full(Frame.blank(1, 1)), null));
        Frame frame = Frame.blank(1, 1);
        assertThrows(NullPointerException.class, () -> AnsiWriter.write(Diff.between(frame, frame), null));
    }

    /**
     * An output stream that records which of its methods are called, in order, and keeps the
     * written bytes.
     *
     * <p>Needed because the contract of {@link AnsiWriter#write} is about the calls themselves:
     * one array write and one flush, or nothing at all.</p>
     *
     * @author Erik Pförtner
     */
    private static final class RecordingStream extends OutputStream {

        @NotNull
        private final List<String> events = new ArrayList<>();

        @NotNull
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        @Override
        public void write(final int b) {
            this.events.add("write(int)");
            this.bytes.write(b);
        }

        @Override
        public void write(@NotNull final byte[] b) {
            this.events.add("write(byte[])");
            this.bytes.writeBytes(b);
        }

        @Override
        public void write(@NotNull final byte[] b, @Range(from = 0, to = Integer.MAX_VALUE) final int off,
                          @Range(from = 0, to = Integer.MAX_VALUE) final int len) {
            this.events.add("write(byte[],int,int)");
            this.bytes.write(b, off, len);
        }

        @Override
        public void flush() {
            this.events.add("flush");
        }
    }
}

package de.splatgames.aether.tui.input;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests {@link InputDecoder}: construction, key decoding in the ground state, escape sequences and
 * the Alt prefix, {@code CSI} and {@code SS3} keys, SGR mouse reports, bracketed paste, the escape
 * timeout, and that any split of a byte stream decodes to the same events as the whole stream.
 *
 * <p>Time is simulated: the decoder under test reads {@link #now}, which each test advances with
 * {@link #at(long)}, so no test sleeps.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
class InputDecoderTest {

    private static final long MS = 1_000_000L;

    @NotNull
    private final long[] now = {0L};

    @NotNull
    private InputDecoder decoder = new InputDecoder(Duration.ofMillis(50), () -> this.now[0]);


    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static byte[] bytes(@NotNull final int... values) {
        byte[] result = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }

    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static byte[] ascii(@NotNull final String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static byte[] concat(@NotNull final byte[]... parts) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            out.writeBytes(part);
        }
        return out.toByteArray();
    }

    private void at(final long millis) {
        this.now[0] = millis * MS;
    }

    @NotNull
    @Unmodifiable
    private List<InputEvent> feed(@NotNull final int... values) {
        byte[] b = bytes(values);
        return this.decoder.feed(b, 0, b.length);
    }

    @NotNull
    @Unmodifiable
    private List<InputEvent> feed(@NotNull final byte[] b) {
        return this.decoder.feed(b, 0, b.length);
    }

    @Contract(value = "_ -> new", pure = true)
    @NotNull
    private static KeyEvent ch(final int codePoint) {
        return new KeyEvent.CharKey(codePoint, Modifiers.NONE);
    }

    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    private static KeyEvent ch(final int codePoint, @NotNull final Modifiers modifiers) {
        return new KeyEvent.CharKey(codePoint, modifiers);
    }

    @Contract(value = "_ -> new", pure = true)
    @NotNull
    private static KeyEvent key(@NotNull final KeyEvent.SpecialKeyType type) {
        return new KeyEvent.SpecialKey(type, Modifiers.NONE);
    }

    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    private static KeyEvent key(@NotNull final KeyEvent.SpecialKeyType type, @NotNull final Modifiers modifiers) {
        return new KeyEvent.SpecialKey(type, modifiers);
    }

    @Contract(value = "_ -> new", pure = true)
    @NotNull
    private static KeyEvent fn(final int number) {
        return new KeyEvent.FunctionKey(number, Modifiers.NONE);
    }

    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    private static KeyEvent fn(final int number, @NotNull final Modifiers modifiers) {
        return new KeyEvent.FunctionKey(number, modifiers);
    }

    @Contract(value = "_, _, _, _ -> new", pure = true)
    @NotNull
    private static MouseEvent mouse(@NotNull final MouseEvent.Action action, @NotNull final MouseEvent.Button button,
                                    final int x, final int y) {
        return new MouseEvent(action, button, x, y, Modifiers.NONE);
    }

    @Contract(value = "_, _, _, _ -> new", pure = true)
    @NotNull
    private static Modifiers mods(final boolean shift, final boolean alt, final boolean control, final boolean meta) {
        return new Modifiers(shift, alt, control, meta);
    }

    @NotNull
    private static final KeyEvent.SpecialKeyType ENTER = KeyEvent.SpecialKeyType.ENTER;
    @NotNull
    private static final KeyEvent.SpecialKeyType TAB = KeyEvent.SpecialKeyType.TAB;
    @NotNull
    private static final KeyEvent.SpecialKeyType BACKSPACE = KeyEvent.SpecialKeyType.BACKSPACE;
    @NotNull
    private static final KeyEvent.SpecialKeyType ESCAPE = KeyEvent.SpecialKeyType.ESCAPE;
    @NotNull
    private static final KeyEvent.SpecialKeyType UP = KeyEvent.SpecialKeyType.UP;
    @NotNull
    private static final KeyEvent.SpecialKeyType DOWN = KeyEvent.SpecialKeyType.DOWN;
    @NotNull
    private static final KeyEvent.SpecialKeyType LEFT = KeyEvent.SpecialKeyType.LEFT;
    @NotNull
    private static final KeyEvent.SpecialKeyType RIGHT = KeyEvent.SpecialKeyType.RIGHT;
    @NotNull
    private static final KeyEvent.SpecialKeyType HOME = KeyEvent.SpecialKeyType.HOME;
    @NotNull
    private static final KeyEvent.SpecialKeyType END = KeyEvent.SpecialKeyType.END;
    @NotNull
    private static final KeyEvent.SpecialKeyType PAGE_UP = KeyEvent.SpecialKeyType.PAGE_UP;
    @NotNull
    private static final KeyEvent.SpecialKeyType PAGE_DOWN = KeyEvent.SpecialKeyType.PAGE_DOWN;
    @NotNull
    private static final KeyEvent.SpecialKeyType INSERT = KeyEvent.SpecialKeyType.INSERT;
    @NotNull
    private static final KeyEvent.SpecialKeyType DELETE = KeyEvent.SpecialKeyType.DELETE;
    @NotNull
    private static final Modifiers SHIFT = Modifiers.SHIFT;
    @NotNull
    private static final Modifiers ALT = Modifiers.ALT;
    @NotNull
    private static final Modifiers CONTROL = Modifiers.CONTROL;


    /**
     * Tests the constructors: the default timeout, argument validation, and that each call reads the
     * clock exactly once.
     *
     * @author Erik Pförtner
     */
    @Nested
    class Construction {

        @Test
        void defaultTimeoutIs50Millis() {
            assertEquals(Duration.ofMillis(50), InputDecoder.DEFAULT_ESCAPE_TIMEOUT);
            assertEquals(Duration.ofMillis(50), new InputDecoder().escapeTimeout());
            assertEquals(Duration.ofMillis(35), new InputDecoder(Duration.ofMillis(35), () -> 0L).escapeTimeout());
        }

        @Test
        void nullArgumentsRejected() {
            NullPointerException timeout = assertThrows(NullPointerException.class,
                    () -> new InputDecoder(null, () -> 0L));
            assertEquals("escapeTimeout", timeout.getMessage());
            NullPointerException clock = assertThrows(NullPointerException.class,
                    () -> new InputDecoder(Duration.ofMillis(50), null));
            assertEquals("nanoClock", clock.getMessage());
        }

        @Test
        void negativeTimeoutRejected() {
            assertThrows(IllegalArgumentException.class, () -> new InputDecoder(Duration.ofNanos(-1), () -> 0L));
            assertThrows(IllegalArgumentException.class, () -> new InputDecoder(Duration.ofMillis(-50), () -> 0L));
        }

        @Test
        void hugeTimeoutRejected() {
            IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                    () -> new InputDecoder(Duration.ofSeconds(Long.MAX_VALUE), () -> 0L));
            assertInstanceOf(ArithmeticException.class, e.getCause());
        }

        @Test
        void zeroTimeoutAllowed() {
            assertEquals(Duration.ZERO, new InputDecoder(Duration.ZERO, () -> 0L).escapeTimeout());
        }

        @Test
        void clockReadOncePerCall() {
            AtomicInteger reads = new AtomicInteger();
            InputDecoder counted = new InputDecoder(Duration.ofMillis(50), () -> {
                reads.incrementAndGet();
                return 0L;
            });
            counted.feed(bytes(0x1B, 0x61), 0, 2);
            assertEquals(1, reads.get());
            counted.feed(bytes(0x1B), 0, 1);
            assertEquals(2, reads.get());
            counted.checkTimeout();
            assertEquals(3, reads.get());
            counted.timeUntilTimeout();
            assertEquals(4, reads.get());
            counted.escapeTimeout();
            assertEquals(4, reads.get());
        }
    }


    /**
     * Tests decoding without escape sequences: printable ASCII, C0 control bytes, UTF-8 including
     * malformed and split input, and the handling of the {@code feed} arguments and its result.
     *
     * @author Erik Pförtner
     */
    @Nested
    class Ground {

        @Test
        void printableAscii() {
            assertEquals(List.of(ch('a'), ch('A'), ch(' '), ch('~'), ch('1')), feed(ascii("aA ~1")));
        }

        @Test
        void controlKeysTable() {
            KeyEvent[] expected = {
                    ch(' ', CONTROL),                     // 00
                    ch('a', CONTROL), ch('b', CONTROL), ch('c', CONTROL), ch('d', CONTROL),
                    ch('e', CONTROL), ch('f', CONTROL), ch('g', CONTROL),       // 01-07
                    key(BACKSPACE, CONTROL),              // 08
                    key(TAB),                             // 09
                    ch('j', CONTROL), ch('k', CONTROL), ch('l', CONTROL),       // 0A-0C
                    key(ENTER),                           // 0D
                    ch('n', CONTROL), ch('o', CONTROL), ch('p', CONTROL), ch('q', CONTROL),
                    ch('r', CONTROL), ch('s', CONTROL), ch('t', CONTROL), ch('u', CONTROL),
                    ch('v', CONTROL), ch('w', CONTROL), ch('x', CONTROL), ch('y', CONTROL),
                    ch('z', CONTROL),                     // 0E-1A
                    null,                                 // 1B: escape, pending
                    ch('\\', CONTROL), ch(']', CONTROL), ch('^', CONTROL), ch('_', CONTROL)  // 1C-1F
            };
            assertEquals(32, expected.length);
            for (int b = 0; b < 0x20; b++) {
                decoder = new InputDecoder(Duration.ofMillis(50), () -> now[0]);
                List<InputEvent> events = feed(b);
                if (b == 0x1B) {
                    assertEquals(List.of(), events);
                    at(50);
                    assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
                    at(0);
                } else {
                    assertEquals(List.of(expected[b]), events, "byte 0x" + Integer.toHexString(b));
                }
            }
            assertEquals(List.of(key(BACKSPACE)), feed(0x7F));
        }

        @Test
        void utf8Characters() {
            assertEquals(List.of(ch(0xE4), ch(0x20AC), ch(0x1F600), ch(0x10FFFF), ch(0xFFFF)),
                    feed(0xC3, 0xA4, 0xE2, 0x82, 0xAC, 0xF0, 0x9F, 0x98, 0x80, 0xF4, 0x8F, 0xBF, 0xBF,
                            0xEF, 0xBF, 0xBF));
        }

        @Test
        void utf8SplitAcrossFeeds() {
            assertEquals(List.of(), feed(0xC3));
            at(10);
            assertEquals(List.of(ch(0xE4)), feed(0xA4));

            assertEquals(List.of(), feed(0xE2));
            assertEquals(List.of(ch(0x20AC)), feed(0x82, 0xAC));

            int[] smiley = {0xF0, 0x9F, 0x98, 0x80};
            for (int split = 1; split < smiley.length; split++) {
                decoder = new InputDecoder(Duration.ofMillis(50), () -> now[0]);
                assertEquals(List.of(), feed(Arrays.copyOfRange(smiley, 0, split)), "split " + split);
                assertEquals(List.of(ch(0x1F600)), feed(Arrays.copyOfRange(smiley, split, 4)), "split " + split);
            }
            for (int i = 0; i < 3; i++) {
                assertEquals(List.of(), feed(smiley[i]));
            }
            assertEquals(List.of(ch(0x1F600)), feed(smiley[3]));
        }

        @Test
        void incompleteUtf8TimesOut() {
            assertEquals(List.of(), feed(0xE2, 0x82));
            at(50);
            assertEquals(List.of(ch(0xFFFD)), decoder.checkTimeout());
            assertEquals(List.of(ch('A')), feed(0x41));
        }

        @Test
        void malformedUtf8() {
            assertEquals(List.of(ch(0xFFFD), ch('A')), feed(0xC3, 0x41));
            assertEquals(List.of(ch(0xFFFD), ch(0xFFFD), ch(0xFFFD)), feed(0xED, 0xA0, 0x80));
            assertEquals(List.of(ch(0xFFFD)), feed(0xF5));
            assertEquals(List.of(ch(0xFFFD), ch(0xFFFD)), feed(0xC0, 0x80));
            assertEquals(List.of(ch(0xFFFD), key(UP)), feed(0xC3, 0x1B, 0x5B, 0x41));
            assertEquals(List.of(ch(0xFFFD), ch(0xE4)), feed(0xC3, 0xC3, 0xA4));
            assertEquals(List.of(ch(0xFFFD), ch(0xFFFD)), feed(0x9B, 0xFF));
            assertEquals(List.of(ch(0xFFFD), key(ENTER)), feed(0xE2, 0x82, 0x0D));
        }

        @Test
        void c1CodePointsDropped() {
            assertEquals(List.of(), feed(0xC2, 0x9B));
            assertEquals(List.of(), feed(0xC2, 0x80));
            assertEquals(List.of(), feed(0xC2, 0x9F));
            assertEquals(List.of(ch(0xA0)), feed(0xC2, 0xA0));
            assertEquals(List.of(key(ESCAPE)), feed(0x1B, 0xC2, 0x9B));
            assertEquals(List.of(ch('x')), feed(0x78));
        }

        @Test
        void largeChunkPreservesOrder() {
            byte[] chunk = new byte[65_536];
            Arrays.fill(chunk, (byte) 0x61);
            List<InputEvent> events = feed(chunk);
            assertEquals(65_536, events.size());
            for (InputEvent event : events) {
                assertEquals(ch('a'), event);
            }

            byte[] mixed = new byte[65_536];
            for (int i = 0; i < mixed.length; i++) {
                mixed[i] = (byte) ('a' + i % 26);
            }
            List<InputEvent> ordered = feed(mixed);
            assertEquals(65_536, ordered.size());
            for (int i = 0; i < ordered.size(); i++) {
                assertEquals(ch('a' + i % 26), ordered.get(i));
            }
        }

        @Test
        void feedHonorsOffsetAndLength() {
            byte[] b = bytes(0x78, 0x1B, 0x5B, 0x41, 0x79);
            assertEquals(List.of(key(UP)), decoder.feed(b, 1, 3));
            assertEquals(List.of(ch('y')), decoder.feed(b, 4, 1));
            assertEquals(List.of(), decoder.feed(b, 5, 0));
            assertEquals(List.of(), decoder.feed(b, 1, 2));
            assertEquals(List.of(key(UP)), decoder.feed(b, 3, 1));
        }

        @Test
        void feedBoundsChecked() {
            assertThrows(NullPointerException.class, () -> decoder.feed(null, 0, 0));
            byte[] b = bytes(0x61, 0x62);
            assertThrows(IndexOutOfBoundsException.class, () -> decoder.feed(b, -1, 1));
            assertThrows(IndexOutOfBoundsException.class, () -> decoder.feed(b, 0, -1));
            assertThrows(IndexOutOfBoundsException.class, () -> decoder.feed(b, 1, 2));
            assertThrows(IndexOutOfBoundsException.class, () -> decoder.feed(b, 3, 0));

            assertEquals(List.of(), feed(0x1B));
            at(100);
            assertThrows(IndexOutOfBoundsException.class, () -> decoder.feed(bytes(0x5B, 0x41), 1, 2));
            // The failed call neither resolved the expired escape nor consumed anything.
            assertEquals(Optional.of(Duration.ZERO), decoder.timeUntilTimeout());
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());

            at(200);
            assertEquals(List.of(), feed(0x1B));
            at(210);
            assertThrows(IndexOutOfBoundsException.class, () -> decoder.feed(bytes(0x5B), 0, 2));
            assertEquals(List.of(key(UP)), feed(0x5B, 0x41));
        }

        @Test
        void resultListIsUnmodifiable() {
            List<InputEvent> events = feed(0x61);
            assertThrows(UnsupportedOperationException.class, () -> events.add(ch('b')));
            List<InputEvent> empty = feed(0x1B);
            assertThrows(UnsupportedOperationException.class, () -> empty.add(ch('b')));
            List<InputEvent> nothing = decoder.checkTimeout();
            assertThrows(UnsupportedOperationException.class, () -> nothing.add(ch('b')));
            at(50);
            List<InputEvent> resolved = decoder.checkTimeout();
            assertEquals(List.of(key(ESCAPE)), resolved);
            assertThrows(UnsupportedOperationException.class, () -> resolved.add(ch('b')));
        }

        @Test
        void feedDoesNotRetainArray() {
            byte[] b = bytes(0x1B, 0x5B, 0x31);
            assertEquals(List.of(), feed(b));
            Arrays.fill(b, (byte) 0x7A);
            assertEquals(List.of(key(END, SHIFT)), feed(0x3B, 0x32, 0x46));
        }
    }


    /**
     * Tests ESC handling: the escape timeout and its boundary, the Alt prefix on keys, UTF-8 and
     * control bytes, and double ESC before sequences, mouse reports and pastes.
     *
     * @author Erik Pförtner
     */
    @Nested
    class EscapeAndAlt {

        @Test
        void escSplitFromSequence() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(10);
            assertEquals(List.of(key(UP)), feed(0x5B, 0x41));
        }

        @Test
        void loneEscapeAtTimeoutBoundary() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(49);
            assertEquals(List.of(), decoder.checkTimeout());
            now[0] = 50 * MS - 1;
            assertEquals(List.of(), decoder.checkTimeout());
            at(50);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(List.of(), decoder.checkTimeout());
        }

        @Test
        void feedResolvesExpiredEscapeFirst() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(80);
            assertEquals(List.of(key(ESCAPE), ch('a')), feed(0x61));
        }

        @Test
        void emptyFeedResolvesExpiredEscape() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(49);
            assertEquals(List.of(), decoder.feed(new byte[0], 0, 0));
            at(50);
            assertEquals(List.of(key(ESCAPE)), decoder.feed(new byte[4], 2, 0));
        }

        @Test
        void emptyFeedDoesNotRestartTimer() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(40);
            assertEquals(List.of(), decoder.feed(new byte[0], 0, 0));
            at(50);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
        }

        @Test
        void timerRestartsPerByte() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(40);
            assertEquals(List.of(), feed(0x5B, 0x31));
            at(60);
            assertEquals(List.of(), decoder.checkTimeout());
            at(70);
            assertEquals(List.of(key(UP, CONTROL)), feed(0x3B, 0x35, 0x41));
        }

        @Test
        void altBracketAndAltShiftO() {
            assertEquals(List.of(), feed(0x1B, 0x5B));
            at(50);
            assertEquals(List.of(ch('[', ALT)), decoder.checkTimeout());

            at(100);
            assertEquals(List.of(), feed(0x1B, 0x4F));
            at(150);
            assertEquals(List.of(ch('O', ALT)), decoder.checkTimeout());
        }

        @Test
        void altBracketThenEscapeInSameChunk() {
            assertEquals(List.of(ch('[', ALT)), feed(0x1B, 0x5B, 0x1B));
            assertEquals(Optional.of(Duration.ofMillis(50)), decoder.timeUntilTimeout());
            at(50);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
        }

        @Test
        void partialCsiBodyStillTakesItsRestAfterTimeout() {
            assertEquals(List.of(), feed(0x1B, 0x5B, 0x31, 0x3B));
            at(50);
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
            assertEquals(List.of(key(UP)), feed(0x41));
            assertEquals(List.of(ch('A')), feed(0x41));
        }

        @Test
        void doubleEscape() {
            assertEquals(List.of(), feed(0x1B, 0x1B));
            at(50);
            assertEquals(List.of(key(ESCAPE, ALT)), decoder.checkTimeout());

            at(100);
            assertEquals(List.of(key(ESCAPE, ALT)), feed(0x1B, 0x1B, 0x1B));
            at(150);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());

            assertEquals(List.of(key(UP, ALT)), feed(0x1B, 0x1B, 0x5B, 0x41));
            assertEquals(List.of(key(TAB, mods(true, true, false, false))), feed(0x1B, 0x1B, 0x5B, 0x5A));
            assertEquals(List.of(key(ESCAPE, ALT), ch('a')), feed(0x1B, 0x1B, 0x61));
            assertEquals(List.of(key(ESCAPE, ALT)), feed(0x1B, 0x1B, 0x1B, 0x1B));
            assertEquals(List.of(), decoder.checkTimeout());
            at(200);
            assertEquals(List.of(key(ESCAPE, ALT)), decoder.checkTimeout());
        }

        @Test
        void altPrefixOnControlKeys() {
            assertEquals(List.of(ch('a', ALT)), feed(0x1B, 0x61));
            assertEquals(List.of(key(ENTER, ALT)), feed(0x1B, 0x0D));
            assertEquals(List.of(key(TAB, ALT)), feed(0x1B, 0x09));
            assertEquals(List.of(key(BACKSPACE, ALT)), feed(0x1B, 0x7F));
            assertEquals(List.of(key(BACKSPACE, mods(false, true, true, false))), feed(0x1B, 0x08));
            assertEquals(List.of(ch('c', mods(false, true, true, false))), feed(0x1B, 0x03));
            assertEquals(List.of(ch(' ', mods(false, true, true, false))), feed(0x1B, 0x00));
            assertEquals(List.of(ch('A', ALT), ch('b')), feed(0x1B, 0x41, 0x62));
        }

        @Test
        void altPrefixTimeoutsWithSecondEscape() {
            assertEquals(List.of(), feed(0x1B, 0x1B, 0x5B));
            at(50);
            assertEquals(List.of(key(ESCAPE, ALT), ch('[')), decoder.checkTimeout());

            at(100);
            assertEquals(List.of(), feed(0x1B, 0x1B, 0x4F));
            at(150);
            assertEquals(List.of(key(ESCAPE, ALT), ch('O')), decoder.checkTimeout());

            at(200);
            assertEquals(List.of(), feed(0x1B, 0x1B, 0x5B, 0x31));
            at(250);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
        }

        @Test
        void escapeBeforeMouseAndPaste() {
            assertEquals(List.of(key(ESCAPE), mouse(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, 0, 0)),
                    feed(0x1B, 0x1B, 0x5B, 0x3C, 0x30, 0x3B, 0x31, 0x3B, 0x31, 0x4D));
            assertEquals(List.of(key(ESCAPE), new PasteEvent("hi")),
                    feed(0x1B, 0x1B, 0x5B, 0x32, 0x30, 0x30, 0x7E, 0x68, 0x69, 0x1B, 0x5B, 0x32, 0x30, 0x31, 0x7E));
            assertEquals(List.of(key(ESCAPE)), feed(0x1B, 0x1B, 0x5B, 0x49));
        }

        @Test
        void altUtf8() {
            assertEquals(List.of(ch(0xE4, ALT)), feed(0x1B, 0xC3, 0xA4));

            at(100);
            assertEquals(List.of(), feed(0x1B));
            at(110);
            assertEquals(List.of(), feed(0xC3));
            at(120);
            assertEquals(List.of(ch(0xE4, ALT)), feed(0xA4));

            assertEquals(List.of(ch(0xFFFD, ALT)), feed(0x1B, 0x80));
            assertEquals(List.of(ch(0xFFFD, ALT), ch('A')), feed(0x1B, 0xC3, 0x41));

            at(200);
            assertEquals(List.of(), feed(0x1B, 0xC3));
            at(250);
            assertEquals(List.of(ch(0xFFFD, ALT)), decoder.checkTimeout());
        }

        @Test
        void zeroTimeout() {
            decoder = new InputDecoder(Duration.ZERO, () -> now[0]);
            assertEquals(List.of(), feed(0x1B));
            assertEquals(Optional.of(Duration.ZERO), decoder.timeUntilTimeout());
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(List.of(key(UP)), feed(0x1B, 0x5B, 0x41));
            assertEquals(List.of(), feed(0x1B));
            assertEquals(List.of(key(ESCAPE), ch('a')), feed(0x61));
        }
    }


    /**
     * Tests {@code CSI} and {@code SS3} key sequences: cursor, editing and function keys, the xterm
     * modifier parameter, back-tab, unsupported and malformed sequences, and overlong or overflowing
     * parameters.
     *
     * @author Erik Pförtner
     */
    @Nested
    class CsiAndSs3 {

        @Test
        void cursorKeysNormalAndApplication() {
            assertEquals(List.of(key(UP), key(DOWN), key(RIGHT), key(LEFT)),
                    feed(ascii("\u001B[A\u001B[B\u001B[C\u001B[D")));
            assertEquals(List.of(key(UP), key(DOWN), key(RIGHT), key(LEFT)),
                    feed(ascii("\u001BOA\u001BOB\u001BOC\u001BOD")));
        }

        @Test
        void homeEndVariants() {
            assertEquals(List.of(key(HOME), key(END)), feed(ascii("\u001B[H\u001B[F")));
            assertEquals(List.of(key(HOME), key(END)), feed(ascii("\u001BOH\u001BOF")));
            assertEquals(List.of(key(HOME), key(END), key(HOME), key(END)),
                    feed(ascii("\u001B[1~\u001B[4~\u001B[7~\u001B[8~")));
            assertEquals(List.of(key(HOME, SHIFT)), feed(ascii("\u001B[1;2H")));
            assertEquals(List.of(key(END, CONTROL)), feed(ascii("\u001B[8;5~")));
        }

        @Test
        void editingKeys() {
            assertEquals(List.of(key(INSERT), key(DELETE), key(PAGE_UP), key(PAGE_DOWN)),
                    feed(ascii("\u001B[2~\u001B[3~\u001B[5~\u001B[6~")));
            assertEquals(List.of(key(DELETE)), feed(0x1B, 0x5B, 0x33, 0x7E));
            assertEquals(List.of(key(DELETE, SHIFT)), feed(0x1B, 0x5B, 0x33, 0x3B, 0x32, 0x7E));
            assertEquals(List.of(key(PAGE_DOWN, ALT)), feed(ascii("\u001B[6;3~")));
            assertEquals(List.of(key(DELETE)), feed(ascii("\u001B[3;~")));
        }

        @Test
        void functionKeysF1ToF20() {
            assertEquals(List.of(fn(1), fn(2), fn(3), fn(4)), feed(ascii("\u001BOP\u001BOQ\u001BOR\u001BOS")));
            assertEquals(List.of(fn(1), fn(2), fn(3), fn(4)), feed(ascii("\u001B[P\u001B[Q\u001B[R\u001B[S")));
            assertEquals(List.of(fn(1), fn(2), fn(3), fn(4)),
                    feed(ascii("\u001B[11~\u001B[12~\u001B[13~\u001B[14~")));
            String[] codes = {"15", "17", "18", "19", "20", "21", "23", "24", "25", "26", "28", "29", "31", "32", "33",
                    "34"};
            for (int i = 0; i < codes.length; i++) {
                assertEquals(List.of(fn(5 + i)), feed(ascii("\u001B[" + codes[i] + "~")), "code " + codes[i]);
            }
            assertEquals(List.of(fn(5, SHIFT)), feed(0x1B, 0x5B, 0x31, 0x35, 0x3B, 0x32, 0x7E));
            assertEquals(List.of(fn(12)), feed(0x1B, 0x5B, 0x32, 0x34, 0x7E));
            assertEquals(List.of(fn(20)), feed(0x1B, 0x5B, 0x33, 0x34, 0x7E));
            assertEquals(List.of(fn(1, SHIFT)), feed(ascii("\u001B[1;2P")));
            assertEquals(List.of(fn(1, CONTROL)), feed(ascii("\u001B[1;5P")));
            assertEquals(List.of(fn(1, ALT)), feed(ascii("\u001B[1;3P")));
            assertEquals(List.of(fn(3, SHIFT)), feed(ascii("\u001B[1;2R")));
        }

        @Test
        void unmappedTildeCodesDropped() {
            for (String code : new String[] {"0", "9", "10", "16", "22", "27", "30", "35", "65535"}) {
                assertEquals(List.of(ch('x')), feed(ascii("\u001B[" + code + "~x")), "code " + code);
            }
        }

        @Test
        void modifierParameters() {
            assertEquals(List.of(key(UP, SHIFT)), feed(0x1B, 0x5B, 0x31, 0x3B, 0x32, 0x41));
            assertEquals(List.of(key(UP, ALT)), feed(ascii("\u001B[1;3A")));
            assertEquals(List.of(key(UP, mods(true, true, false, false))), feed(ascii("\u001B[1;4A")));
            assertEquals(List.of(key(UP, CONTROL)), feed(ascii("\u001B[1;5A")));
            assertEquals(List.of(key(UP, mods(true, false, true, false))), feed(ascii("\u001B[1;6A")));
            assertEquals(List.of(key(UP, mods(false, true, true, false))), feed(ascii("\u001B[1;7A")));
            assertEquals(List.of(key(UP, mods(true, true, true, false))), feed(ascii("\u001B[1;8A")));
            assertEquals(List.of(key(UP, Modifiers.META)), feed(ascii("\u001B[1;9A")));
            assertEquals(List.of(key(UP, mods(true, false, false, true))), feed(ascii("\u001B[1;10A")));
            assertEquals(List.of(key(UP, mods(false, false, true, true))), feed(ascii("\u001B[1;13A")));
            assertEquals(List.of(key(UP, mods(true, true, true, true))), feed(ascii("\u001B[1;16A")));
            assertEquals(List.of(key(UP)), feed(ascii("\u001B[1;0A")));
            assertEquals(List.of(key(UP)), feed(ascii("\u001B[1;1A")));
            assertEquals(List.of(key(UP)), feed(ascii("\u001B[1;17A")));
            assertEquals(List.of(key(UP, SHIFT)), feed(ascii("\u001B[1;18A")));
            assertEquals(List.of(key(UP)), feed(ascii("\u001B[1A")));
            assertEquals(List.of(key(UP)), feed(ascii("\u001B[;A")));
            assertEquals(List.of(key(UP, CONTROL)), feed(0x1B, 0x5B, 0x3B, 0x35, 0x41));
            assertEquals(List.of(key(LEFT, SHIFT)), feed(ascii("\u001B[1;2D")));
            assertEquals(List.of(ch('x')), feed(0x1B, 0x5B, 0x32, 0x41, 0x78));
            assertEquals(List.of(ch('x')), feed(ascii("\u001B[1;2;3Ax")));
            assertEquals(List.of(key(UP, ALT)), feed(ascii("\u001B\u001B[1;3A")));
        }

        @Test
        void backTab() {
            assertEquals(List.of(key(TAB, SHIFT)), feed(0x1B, 0x5B, 0x5A));
            assertEquals(List.of(key(TAB, mods(true, false, true, false))), feed(ascii("\u001B[1;5Z")));
            assertEquals(List.of(key(TAB, SHIFT)), feed(ascii("\u001B[1;2Z")));
            assertEquals(List.of(ch('x')), feed(ascii("\u001B[3Zx")));
        }

        @Test
        void ctrlF3NotCursorReport() {
            assertEquals(List.of(fn(3, CONTROL)), feed(0x1B, 0x5B, 0x31, 0x3B, 0x35, 0x52));
            assertEquals(List.of(ch('x')), feed(0x1B, 0x5B, 0x31, 0x32, 0x3B, 0x34, 0x30, 0x52, 0x78));
        }

        @Test
        void unknownSequencesDropped() {
            byte[][] dropped = {
                    bytes(0x1B, 0x5B, 0x31, 0x36, 0x7E),             // code 16
                    bytes(0x1B, 0x5B, 0x7E),                         // no field
                    bytes(0x1B, 0x5B, 0x33, 0x3B, 0x32, 0x3B, 0x31, 0x7E), // three fields
                    bytes(0x1B, 0x5B, 0x3B, 0x32, 0x7E),             // field 1 absent
                    bytes(0x1B, 0x4F, 0x61),                         // unknown SS3 final
                    bytes(0x1B, 0x4F, 0x5A),
                    bytes(0x1B, 0x5B, 0x3F, 0x31, 0x7E),             // private marker
                    bytes(0x1B, 0x5B, 0x31, 0x20, 0x7E),             // intermediate
                    bytes(0x1B, 0x5B, 0x31, 0x3A, 0x32, 0x41),       // colon
                    bytes(0x1B, 0x5B, 0x49),                         // focus in
                    bytes(0x1B, 0x5B, 0x4F),                         // focus out
                    bytes(0x1B, 0x5B, 0x4D),                         // X10 mouse final without marker
                    bytes(0x1B, 0x5B, 0x39, 0x37, 0x75),             // CSI u
                    bytes(0x1B, 0x5B, 0x32, 0x37, 0x3B, 0x35, 0x3B, 0x39, 0x37, 0x7E), // modifyOtherKeys
                    bytes(0x1B, 0x5B, 0x3E, 0x41),                   // marker on a cursor key
                    bytes(0x1B, 0x5B, 0x31, 0x3F, 0x41),             // marker after the first byte
                    bytes(0x1B, 0x5B, 0x3C, 0x41),                   // < with a non-mouse final
                    bytes(0x1B, 0x5B, 0x3D, 0x30, 0x3B, 0x31, 0x3B, 0x31, 0x4D), // = with a mouse final
            };
            for (byte[] sequence : dropped) {
                decoder = new InputDecoder(Duration.ofMillis(50), () -> now[0]);
                assertEquals(List.of(ch('x')), feed(concat(sequence, ascii("x"))), Arrays.toString(sequence));
                assertEquals(Optional.empty(), decoder.timeUntilTimeout(), Arrays.toString(sequence));
            }
            assertEquals(List.of(fn(1)), feed(0x1B, 0x5B, 0x5B, 0x41));
        }

        @Test
        void controlByteAbortsCsi() {
            assertEquals(List.of(key(ENTER)), feed(0x1B, 0x5B, 0x31, 0x0D));
            assertEquals(List.of(ch('[', ALT), key(ENTER)), feed(0x1B, 0x5B, 0x0D));
            assertEquals(List.of(ch('[', ALT), ch(0xE4)), feed(0x1B, 0x5B, 0xC3, 0xA4));
            assertEquals(List.of(ch('[', ALT), key(BACKSPACE)), feed(0x1B, 0x5B, 0x7F));
            assertEquals(List.of(key(ESCAPE), key(TAB)), feed(0x1B, 0x1B, 0x5B, 0x31, 0x09));
            assertEquals(List.of(key(ESCAPE, ALT), ch('['), key(ENTER)), feed(0x1B, 0x1B, 0x5B, 0x0D));
            assertEquals(List.of(), feed(0x1B, 0x5B, 0x31, 0x1B));
            assertEquals(List.of(key(UP)), feed(0x5B, 0x41));
        }

        @Test
        void overlongCsiIgnoredUntilFinal() {
            byte[] sixtyFiveDigits = new byte[65];
            Arrays.fill(sixtyFiveDigits, (byte) 0x31);
            assertEquals(List.of(ch('b')), feed(concat(bytes(0x1B, 0x5B), sixtyFiveDigits, bytes(0x41, 0x62))));

            byte[] sixtyFourDigits = new byte[64];
            Arrays.fill(sixtyFourDigits, (byte) 0x31);
            assertEquals(List.of(ch('b')), feed(concat(bytes(0x1B, 0x5B), sixtyFourDigits, bytes(0x41, 0x62))));

            // 61 zeros, "1", ";", "5": exactly 64 bytes, a valid Ctrl+Up.
            byte[] body64 = concat(ascii("0".repeat(61)), ascii("1;5"));
            assertEquals(64, body64.length);
            assertEquals(List.of(key(UP, CONTROL)), feed(concat(bytes(0x1B, 0x5B), body64, bytes(0x41))));
            byte[] body65 = concat(ascii("0".repeat(62)), ascii("1;5"));
            assertEquals(List.of(ch('b')), feed(concat(bytes(0x1B, 0x5B), body65, bytes(0x41, 0x62))));

            assertEquals(List.of(key(ENTER)), feed(concat(bytes(0x1B, 0x5B), sixtyFiveDigits, bytes(0x0D))));
            assertEquals(List.of(key(ESCAPE), ch('b')),
                    feed(concat(bytes(0x1B, 0x1B, 0x5B), sixtyFiveDigits, bytes(0x41, 0x62))));

            assertEquals(List.of(), feed(concat(bytes(0x1B, 0x5B), sixtyFiveDigits)));
            assertEquals(List.of(), feed(ascii(";;;")));
            at(50);
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
            assertEquals(List.of(ch('1'), ch('2'), ch(';'), ch('3')), feed(ascii("12;3")));
            assertEquals(List.of(ch('A')), feed(0x41));
        }

        @Test
        void parameterOverflowDropped() {
            assertEquals(List.of(ch('x')), feed(concat(ascii("\u001B[<0;99999999999;1M"), ascii("x"))));
            assertEquals(List.of(ch('x')), feed(ascii("\u001B[<0;65536;1Mx")));
            assertEquals(List.of(mouse(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, 65534, 0)),
                    feed(ascii("\u001B[<0;65535;1M")));
            assertEquals(List.of(ch('x')), feed(ascii("\u001B[65536~x")));
            assertEquals(List.of(ch('x')), feed(ascii("\u001B[1;99999999999999999999Ax")));
            assertEquals(List.of(key(UP)), feed(ascii("\u001B[0000000000000000000001A")));
        }

        @Test
        void ss3AbortBecomesAltO() {
            assertEquals(List.of(ch('O', ALT), ch('5'), ch('A')), feed(0x1B, 0x4F, 0x35, 0x41));
            assertEquals(List.of(ch('O', ALT), key(ENTER)), feed(0x1B, 0x4F, 0x0D));
            assertEquals(List.of(key(ESCAPE, ALT), ch('O'), ch('5')), feed(0x1B, 0x1B, 0x4F, 0x35));
            assertEquals(List.of(ch('O', ALT)), feed(0x1B, 0x4F, 0x1B));
            assertEquals(List.of(key(UP)), feed(0x5B, 0x41));
            assertEquals(List.of(key(ENTER)), feed(0x1B, 0x4F, 0x4D));
            assertEquals(List.of(fn(1)), feed(0x1B, 0x4F, 0x50));
            assertEquals(List.of(fn(4, ALT)), feed(0x1B, 0x1B, 0x4F, 0x53));
            assertEquals(List.of(key(ESCAPE)), feed(0x1B, 0x1B, 0x4F, 0x61));
        }
    }


    /**
     * Tests SGR mouse reports: every button, action and modifier bit, malformed reports, reports
     * split at every byte, and a report broken up by the timeout.
     *
     * @author Erik Pförtner
     */
    @Nested
    class Mouse {

        @NotNull
        private static final MouseEvent.Action PRESS = MouseEvent.Action.PRESS;
        @NotNull
        private static final MouseEvent.Action RELEASE = MouseEvent.Action.RELEASE;
        @NotNull
        private static final MouseEvent.Action DRAG = MouseEvent.Action.DRAG;
        @NotNull
        private static final MouseEvent.Action MOVE = MouseEvent.Action.MOVE;
        @NotNull
        private static final MouseEvent.Button B_NONE = MouseEvent.Button.NONE;
        @NotNull
        private static final MouseEvent.Button B_LEFT = MouseEvent.Button.LEFT;
        @NotNull
        private static final MouseEvent.Button B_MIDDLE = MouseEvent.Button.MIDDLE;
        @NotNull
        private static final MouseEvent.Button B_RIGHT = MouseEvent.Button.RIGHT;

        private record Row(@NotNull String report, @Nullable MouseEvent expected) {
        }

        @Test
        void sgrMouseTable() {
            List<Row> rows = List.of(
                    new Row("<0;1;1M", mouse(PRESS, B_LEFT, 0, 0)),
                    new Row("<0;1;1m", mouse(RELEASE, B_LEFT, 0, 0)),
                    new Row("<1;7;8M", mouse(PRESS, B_MIDDLE, 6, 7)),
                    new Row("<1;7;8m", mouse(RELEASE, B_MIDDLE, 6, 7)),
                    new Row("<2;10;5M", mouse(PRESS, B_RIGHT, 9, 4)),
                    new Row("<2;10;5m", mouse(RELEASE, B_RIGHT, 9, 4)),
                    new Row("<3;5;5m", mouse(RELEASE, B_NONE, 4, 4)),
                    new Row("<3;5;5M", null),
                    new Row("<32;3;4M", mouse(DRAG, B_LEFT, 2, 3)),
                    new Row("<33;3;4M", mouse(DRAG, B_MIDDLE, 2, 3)),
                    new Row("<34;3;4m", mouse(DRAG, B_RIGHT, 2, 3)),
                    new Row("<35;3;4M", mouse(MOVE, B_NONE, 2, 3)),
                    new Row("<64;1;1M", mouse(MouseEvent.Action.SCROLL_UP, B_NONE, 0, 0)),
                    new Row("<65;1;1M", mouse(MouseEvent.Action.SCROLL_DOWN, B_NONE, 0, 0)),
                    new Row("<66;2;3M", mouse(MouseEvent.Action.SCROLL_LEFT, B_NONE, 1, 2)),
                    new Row("<67;2;3M", mouse(MouseEvent.Action.SCROLL_RIGHT, B_NONE, 1, 2)),
                    new Row("<64;1;1m", null),
                    new Row("<96;1;1M", null),
                    new Row("<128;1;1M", null),
                    new Row("<129;1;1m", null),
                    new Row("<256;1;1M", null),
                    new Row("<4;1;1M", new MouseEvent(PRESS, B_LEFT, 0, 0, SHIFT)),
                    new Row("<8;1;1M", new MouseEvent(PRESS, B_LEFT, 0, 0, ALT)),
                    new Row("<16;1;1M", new MouseEvent(PRESS, B_LEFT, 0, 0, CONTROL)),
                    new Row("<28;1;1M", new MouseEvent(PRESS, B_LEFT, 0, 0, mods(true, true, true, false))),
                    new Row("<69;1;1M", new MouseEvent(MouseEvent.Action.SCROLL_DOWN, B_NONE, 0, 0, SHIFT)),
                    new Row("<51;9;9M", new MouseEvent(MOVE, B_NONE, 8, 8, CONTROL)),
                    new Row("<0;0;0M", mouse(PRESS, B_LEFT, 0, 0)),
                    new Row("<0;1M", null),
                    new Row("<0;;1M", null),
                    new Row("<;1;1M", null),
                    new Row("<0;1;M", null),
                    new Row("<0;1;1;1M", null),
                    new Row("<M", null),
                    new Row("<0;70000;1M", null),
                    new Row("<0;1;<1M", null),
                    new Row("<0;300;2M", mouse(PRESS, B_LEFT, 299, 1)));
            for (Row row : rows) {
                decoder = new InputDecoder(Duration.ofMillis(50), () -> now[0]);
                List<InputEvent> events = feed(ascii("\u001B[" + row.report() + "x"));
                List<InputEvent> expected = row.expected() == null
                        ? List.of(ch('x'))
                        : List.of(row.expected(), ch('x'));
                assertEquals(expected, events, row.report());
            }
        }

        @Test
        void mouseSplitAtEveryBoundary() {
            byte[] report = ascii("\u001B[<2;120;45M");
            MouseEvent expected = mouse(PRESS, B_RIGHT, 119, 44);
            for (int split = 1; split < report.length; split++) {
                decoder = new InputDecoder(Duration.ofMillis(50), () -> now[0]);
                at(0);
                assertEquals(List.of(), decoder.feed(report, 0, split), "split " + split);
                at(40);
                assertEquals(List.of(expected), decoder.feed(report, split, report.length - split), "split " + split);
            }
            decoder = new InputDecoder(Duration.ofMillis(50), () -> now[0]);
            List<InputEvent> all = new ArrayList<>();
            for (int i = 0; i < report.length; i++) {
                at(i * 40L);
                all.addAll(decoder.feed(report, i, 1));
            }
            assertEquals(List.of(expected), all);
        }

        @Test
        void mouseReportDelayedPastTimeoutStillDecodes() {
            at(0);
            assertEquals(List.of(), feed(0x1B, 0x5B, 0x3C, 0x30));
            at(80);
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(List.of(mouse(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, 0, 0)),
                    feed(0x3B, 0x31, 0x3B, 0x31, 0x4D));

            at(100);
            assertEquals(List.of(), feed(ascii("\u001B[<35;10;")));
            at(10_000);
            assertEquals(List.of(mouse(MouseEvent.Action.MOVE, MouseEvent.Button.NONE, 9, 4)), feed(ascii("5M")));
        }
    }


    /**
     * Tests bracketed paste: verbatim content, empty pastes, markers split across calls, near-miss
     * markers inside the content, independence from the clock, and the bytes around a paste.
     *
     * @author Erik Pförtner
     */
    @Nested
    class Paste {

        @NotNull
        private static final byte[] START = bytes(0x1B, 0x5B, 0x32, 0x30, 0x30, 0x7E);
        @NotNull
        private static final byte[] END_MARKER = bytes(0x1B, 0x5B, 0x32, 0x30, 0x31, 0x7E);

        @Test
        void pasteContentVerbatim() {
            assertEquals(List.of(new PasteEvent("a\rb\t\u001B[A")),
                    feed(concat(START, bytes(0x61, 0x0D, 0x62, 0x09, 0x1B, 0x5B, 0x41), END_MARKER)));
            assertEquals(List.of(new PasteEvent("x\ny\u0003\u0000\u007F")),
                    feed(concat(START, bytes(0x78, 0x0A, 0x79, 0x03, 0x00, 0x7F), END_MARKER)));
        }

        @Test
        void emptyPaste() {
            assertEquals(List.of(new PasteEvent("")), feed(concat(START, END_MARKER)));
        }

        @Test
        void endMarkerSplitAcrossFeeds() {
            for (int split = 1; split < END_MARKER.length; split++) {
                decoder = new InputDecoder(Duration.ofMillis(50), () -> now[0]);
                assertEquals(List.of(), feed(concat(START, ascii("hi"), Arrays.copyOfRange(END_MARKER, 0, split))),
                        "split " + split);
                assertEquals(List.of(new PasteEvent("hi")),
                        feed(Arrays.copyOfRange(END_MARKER, split, END_MARKER.length)), "split " + split);
            }
            decoder = new InputDecoder(Duration.ofMillis(50), () -> now[0]);
            assertEquals(List.of(), feed(0x1B, 0x5B, 0x32, 0x30));
            assertEquals(List.of(), feed(0x30, 0x7E));
            assertEquals(List.of(), feed(0x1B, 0x5B, 0x32, 0x30));
            assertEquals(List.of(new PasteEvent("")), feed(0x31, 0x7E));
        }

        @Test
        void nearMissMarkerIsContent() {
            assertEquals(List.of(new PasteEvent("\u001B[202~")),
                    feed(concat(START, bytes(0x1B, 0x5B, 0x32, 0x30, 0x32, 0x7E), END_MARKER)));
            assertEquals(List.of(new PasteEvent("\u001B[2x\u001B[20")),
                    feed(concat(START, ascii("\u001B[2x\u001B[20"), END_MARKER)));
            assertEquals(List.of(new PasteEvent("\u001B[200~in\u001B[201")),
                    feed(concat(START, START, ascii("in\u001B[201"), END_MARKER)));
        }

        @Test
        void escapeInsidePasteThenMarker() {
            assertEquals(List.of(new PasteEvent("\u001B")),
                    feed(concat(START, bytes(0x1B, 0x1B, 0x5B, 0x32, 0x30, 0x31, 0x7E))));
            assertEquals(List.of(new PasteEvent("\u001B[2\u001B")),
                    feed(concat(START, bytes(0x1B, 0x5B, 0x32, 0x1B, 0x1B, 0x5B, 0x32, 0x30, 0x31, 0x7E))));
        }

        @Test
        void pasteWaitsUpToThePasteTimeoutBetweenBytes() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("abc"), bytes(0x1B))));
            assertEquals(Optional.of(Duration.ofSeconds(10)), decoder.timeUntilTimeout());
            at(9_999);
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(Optional.of(Duration.ofMillis(1)), decoder.timeUntilTimeout());
            assertEquals(List.of(), feed(0xC3));
            assertEquals(Optional.of(Duration.ofSeconds(10)), decoder.timeUntilTimeout());
            at(19_998);
            assertEquals(List.of(), feed(0xA4, 0xE2, 0x82));
            at(29_997);
            assertEquals(List.of(), feed(0xAC, 0xFF, 0xED, 0xA0, 0x80, 0xE2, 0x82));
            assertEquals(List.of(new PasteEvent("abc\u001B\u00E4\u20AC\uFFFD\uFFFD\uFFFD\uFFFD\uFFFD")),
                    feed(END_MARKER));
        }

        @Test
        void bytesAfterPasteDecodeAsKeys() {
            assertEquals(List.of(new PasteEvent("p"), ch('a'), key(UP)),
                    feed(concat(START, ascii("p"), END_MARKER, ascii("a\u001B[A"))));
            assertEquals(List.of(new PasteEvent("q")), feed(concat(START, ascii("q"), END_MARKER, bytes(0x1B))));
            assertEquals(Optional.of(Duration.ofMillis(50)), decoder.timeUntilTimeout());
            at(50);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
        }

        @Test
        void pasteStartSplitAcrossFeeds() {
            for (int split = 1; split < START.length; split++) {
                decoder = new InputDecoder(Duration.ofMillis(50), () -> now[0]);
                assertEquals(List.of(), feed(Arrays.copyOfRange(START, 0, split)), "split " + split);
                assertEquals(List.of(new PasteEvent("\r")),
                        feed(concat(Arrays.copyOfRange(START, split, START.length), bytes(0x0D), END_MARKER)),
                        "split " + split);
            }
        }

        @Test
        void strayEndMarkerDropped() {
            assertEquals(List.of(ch('x')), feed(concat(END_MARKER, ascii("x"))));
        }

        @Test
        void pasteStartWithModifierDropped() {
            assertEquals(List.of(ch('x')), feed(0x1B, 0x5B, 0x32, 0x30, 0x30, 0x3B, 0x32, 0x7E, 0x78));
            assertEquals(List.of(ch('x')), feed(ascii("\u001B[?200~x")));
            assertEquals(List.of(key(ENTER)), feed(0x0D));
        }
    }


    /**
     * Tests the escape timeout API: the values of {@code timeUntilTimeout}, a clock that goes
     * backwards or wraps around, and {@code checkTimeout} with nothing to resolve.
     *
     * @author Erik Pförtner
     */
    @Nested
    class Timing {

        @Test
        void timeUntilTimeoutValues() {
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
            at(0);
            feed(0x1B);
            assertEquals(Optional.of(Duration.ofMillis(50)), decoder.timeUntilTimeout());
            at(30);
            assertEquals(Optional.of(Duration.ofMillis(20)), decoder.timeUntilTimeout());
            at(50);
            assertEquals(Optional.of(Duration.ZERO), decoder.timeUntilTimeout());
            at(500);
            assertEquals(Optional.of(Duration.ZERO), decoder.timeUntilTimeout());
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());

            at(600);
            feed(0xE2);
            at(610);
            assertEquals(Optional.of(Duration.ofMillis(40)), decoder.timeUntilTimeout());
            feed(0x82);
            assertEquals(Optional.of(Duration.ofMillis(50)), decoder.timeUntilTimeout());
        }

        @Test
        void clockBackwardsNotExpired() {
            at(1_000);
            feed(0x1B);
            at(900);
            assertEquals(Optional.of(Duration.ofMillis(50)), decoder.timeUntilTimeout());
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(List.of(key(UP)), feed(0x5B, 0x41));
        }

        @SuppressWarnings("ConstantOverflow")
        @Test
        void clockWrapAround() {
            now[0] = Long.MAX_VALUE - 10;
            assertEquals(List.of(), feed(0x1B));
            now[0] = Long.MAX_VALUE - 10 + 30 * MS;
            assertEquals(Optional.of(Duration.ofMillis(20)), decoder.timeUntilTimeout());
            assertEquals(List.of(), decoder.checkTimeout());
            now[0] = Long.MAX_VALUE - 10 + 60 * MS;
            assertEquals(true, now[0] < 0);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
        }

        @Test
        void checkTimeoutWhenNothingPending() {
            assertSame(List.of(), decoder.checkTimeout());
            at(1_000_000);
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(List.of(ch('a')), feed(0x61));
            at(2_000_000);
            assertEquals(List.of(), decoder.checkTimeout());
        }

        @Test
        void checkTimeoutIsIdempotent() {
            assertEquals(List.of(), feed(0x1B, 0x5B));
            at(100);
            assertEquals(List.of(ch('[', ALT)), decoder.checkTimeout());
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(List.of(ch('A')), feed(0x41));
        }
    }


    /**
     * Tests the function keys F1-F5 of the Linux text console, {@code ESC [ [ A} to
     * {@code ESC [ [ E}: complete, split between reads, with an Alt prefix, broken off, and timed
     * out.
     *
     * @author Erik Pförtner
     */
    @Nested
    class ConsoleFunctionKeys {

        @Test
        void allFiveKeysDecode() {
            assertEquals(List.of(fn(1)), feed(ascii("\u001B[[A")));
            assertEquals(List.of(fn(2)), feed(ascii("\u001B[[B")));
            assertEquals(List.of(fn(3)), feed(ascii("\u001B[[C")));
            assertEquals(List.of(fn(4)), feed(ascii("\u001B[[D")));
            assertEquals(List.of(fn(5)), feed(ascii("\u001B[[E")));
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
        }

        @Test
        void everySplitBetweenTwoReadsDecodes() {
            for (char last = 'A'; last <= 'E'; last++) {
                byte[] sequence = ascii("\u001B[[" + last);
                for (int split = 1; split < sequence.length; split++) {
                    decoder = new InputDecoder(Duration.ofMillis(50), () -> now[0]);
                    at(0);
                    assertEquals(List.of(), feed(Arrays.copyOfRange(sequence, 0, split)), last + " split " + split);
                    at(49);
                    assertEquals(List.of(fn(last - 'A' + 1)),
                            feed(Arrays.copyOfRange(sequence, split, sequence.length)), last + " split " + split);
                }
            }
        }

        @Test
        void altPrefixApplies() {
            assertEquals(List.of(fn(2, ALT)), feed(ascii("\u001B\u001B[[B")));
        }

        @Test
        void otherFinalByteIsDropped() {
            assertEquals(List.of(ch('x')), feed(ascii("\u001B[[Fx")));
            assertEquals(List.of(ch('x')), feed(ascii("\u001B[[~x")));
            assertEquals(List.of(key(ESCAPE), ch('x')), feed(ascii("\u001B\u001B[[Zx")));
        }

        @Test
        void nonFinalByteResolvesAsAltBracketAndBracket() {
            assertEquals(List.of(ch('[', ALT), ch('['), ch('1')), feed(ascii("\u001B[[1")));
            assertEquals(List.of(ch('[', ALT), ch('['), key(ENTER)), feed(ascii("\u001B[[\r")));
            assertEquals(List.of(ch('[', ALT), ch('['), key(UP)), feed(ascii("\u001B[[\u001B[A")));
        }

        @Test
        void timeoutResolvesAsAltBracketAndBracket() {
            at(0);
            assertEquals(List.of(), feed(ascii("\u001B[[")));
            assertEquals(Optional.of(Duration.ofMillis(50)), decoder.timeUntilTimeout());
            at(50);
            assertEquals(List.of(ch('[', ALT), ch('[')), decoder.checkTimeout());
            assertEquals(List.of(ch('A')), feed(0x41));

            at(100);
            assertEquals(List.of(), feed(ascii("\u001B\u001B[[")));
            at(150);
            assertEquals(List.of(key(ESCAPE, ALT), ch('['), ch('[')), decoder.checkTimeout());
        }

        @Test
        void bracketAfterParametersStillEndsTheSequence() {
            assertEquals(List.of(ch('A')), feed(ascii("\u001B[1[A")));
        }
    }


    /**
     * Tests escape sequences with parameters whose escape timeout passes before their final byte:
     * the rest is still taken as part of the sequence, a late paste start still opens a paste, and
     * the sequence holds no timer until more of it arrives.
     *
     * @author Erik Pförtner
     */
    @Nested
    class LateSequences {

        @NotNull
        private static final byte[] START = bytes(0x1B, 0x5B, 0x32, 0x30, 0x30, 0x7E);
        @NotNull
        private static final byte[] END_MARKER = bytes(0x1B, 0x5B, 0x32, 0x30, 0x31, 0x7E);

        @Test
        void pasteStartDelayedAfterEveryParameterByteStillOpensThePaste() {
            for (int split = 3; split < START.length; split++) {
                decoder = new InputDecoder(Duration.ofMillis(50), () -> now[0]);
                at(0);
                assertEquals(List.of(), feed(Arrays.copyOfRange(START, 0, split)), "split " + split);
                at(500);
                assertEquals(List.of(), decoder.checkTimeout(), "split " + split);
                assertEquals(Optional.empty(), decoder.timeUntilTimeout(), "split " + split);
                at(1_000);
                assertEquals(List.of(new PasteEvent("q\r")),
                        feed(concat(Arrays.copyOfRange(START, split, START.length), ascii("q\r"), END_MARKER)),
                        "split " + split);
            }
        }

        @Test
        void lateSequenceIsResolvedByFeedToo() {
            at(0);
            assertEquals(List.of(), feed(ascii("\u001B[20")));
            at(500);
            assertEquals(List.of(new PasteEvent("q")), feed(concat(ascii("0~q"), END_MARKER)));
        }

        @Test
        void escapeBeforeALateSequenceIsReportedOnceAtTheTimeout() {
            at(0);
            assertEquals(List.of(), feed(ascii("\u001B\u001B[1;")));
            at(50);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(List.of(key(UP, CONTROL)), feed(ascii("5A")));
        }

        @Test
        void controlByteStillEndsALateSequence() {
            at(0);
            assertEquals(List.of(), feed(ascii("\u001B[12")));
            at(50);
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(List.of(key(ENTER), ch('x')), feed(ascii("\rx")));
            assertEquals(List.of(), feed(ascii("\u001B[12")));
            at(100);
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(List.of(key(DOWN)), feed(ascii("\u001B[B")));
        }

        @Test
        void aNewSequenceAfterALateOneHasItsOwnTimer() {
            at(0);
            assertEquals(List.of(), feed(ascii("\u001B[1")));
            at(50);
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(List.of(key(HOME)), feed(ascii("~")));
            assertEquals(List.of(), feed(0x1B));
            assertEquals(Optional.of(Duration.ofMillis(50)), decoder.timeUntilTimeout());
            at(100);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(List.of(), feed(0xC3));
            assertEquals(Optional.of(Duration.ofMillis(50)), decoder.timeUntilTimeout());
        }

        @Test
        void keySequencesDelayedAfterTheirThirdByteDecodeUnchanged() {
            // Property: whatever pause falls between two bytes of a sequence after its third byte,
            // the sequence decodes to the same events as without it.
            byte[][] sequences = {
                    ascii("\u001B[1;5A"), ascii("\u001B[15;2~"), ascii("\u001B[<0;10;5M"),
                    ascii("\u001B[<35;200;100m"), ascii("\u001B[24;3~"), ascii("\u001B[1;5Z"),
            };
            for (long seed = 1; seed <= 200; seed++) {
                SplittableRandom random = new SplittableRandom(seed);
                byte[] sequence = sequences[random.nextInt(sequences.length)];
                List<InputEvent> expected = new InputDecoder(Duration.ofMillis(50), () -> 0L)
                        .feed(sequence, 0, sequence.length);
                long[] clock = {0L};
                InputDecoder slow = new InputDecoder(Duration.ofMillis(50), () -> clock[0]);
                List<InputEvent> events = new ArrayList<>(slow.feed(sequence, 0, 3));
                int pauseBefore = random.nextInt(3, sequence.length);
                for (int i = 3; i < sequence.length; i++) {
                    if (i == pauseBefore) {
                        clock[0] += random.nextLong(0, 2_000) * MS;
                        events.addAll(slow.checkTimeout());
                    }
                    events.addAll(slow.feed(sequence, i, 1));
                }
                assertEquals(expected, events, "seed " + seed);
            }
        }
    }


    /**
     * Tests a pause directly after {@code ESC} or {@code ESC [}: the keys reported at the escape
     * timeout stay reported, but a paste start or a mouse report whose rest arrives later still
     * decodes as that sequence, and typed keys after Escape or Alt+{@code [} still arrive as keys.
     *
     * @author Erik Pförtner
     */
    @Nested
    class StallAfterIntroducer {

        @NotNull
        private static final byte[] END_MARKER = bytes(0x1B, 0x5B, 0x32, 0x30, 0x31, 0x7E);

        @Test
        void pasteStartDelayedAfterEscapeStillOpensThePaste() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(50);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            at(1_000);
            assertEquals(List.of(new PasteEvent("q\r")), feed(concat(ascii("[200~q\r"), END_MARKER)));
            assertEquals(List.of(ch('x')), feed(ascii("x")));
        }

        @Test
        void pasteStartDelayedAfterEscapeBracketStillOpensThePaste() {
            at(0);
            assertEquals(List.of(), feed(0x1B, 0x5B));
            at(50);
            assertEquals(List.of(ch('[', ALT)), decoder.checkTimeout());
            at(1_000);
            assertEquals(List.of(new PasteEvent("q\r")), feed(concat(ascii("200~q\r"), END_MARKER)));
        }

        @Test
        void feedResolvesTheEscapeAndStillOpensTheLatePaste() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(500);
            assertEquals(List.of(key(ESCAPE), new PasteEvent("q\r")), feed(concat(ascii("[200~q\r"), END_MARKER)));

            at(1_000);
            assertEquals(List.of(), feed(0x1B, 0x5B));
            at(1_500);
            assertEquals(List.of(ch('[', ALT), new PasteEvent("r")), feed(concat(ascii("200~r"), END_MARKER)));
        }

        @Test
        void pasteStartWithAPauseAfterEveryByteGivesUpAtTheThirdPause() {
            byte[] start = ascii("\u001B[200~");
            List<InputEvent> events = new ArrayList<>();
            for (int i = 0; i < start.length; i++) {
                at(i * 1_000L);
                events.addAll(decoder.feed(start, i, 1));
                at(i * 1_000L + 500);
                events.addAll(decoder.checkTimeout());
            }
            at(10_000);
            events.addAll(feed(concat(ascii("q\r"), END_MARKER)));
            assertEquals(List.of(key(ESCAPE), ch('['), ch('2'), ch('0'), ch('0'), ch('~'), ch('q'), key(ENTER)),
                    events);
        }

        @Test
        void mouseReportDelayedAfterEscapeOrEscapeBracketStillDecodes() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(80);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(List.of(mouse(MouseEvent.Action.MOVE, MouseEvent.Button.NONE, 9, 4)),
                    feed(ascii("[<35;10;5M")));

            at(100);
            assertEquals(List.of(), feed(0x1B, 0x5B));
            at(10_000);
            assertEquals(List.of(ch('[', ALT), mouse(MouseEvent.Action.MOVE, MouseEvent.Button.NONE, 9, 4)),
                    feed(ascii("<35;10;5M")));
        }

        @Test
        void loneEscapeStillArrivesAtTheEscapeTimeout() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(49);
            assertEquals(List.of(), decoder.checkTimeout());
            at(50);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
        }

        @Test
        void keysTypedAfterEscapeArriveAsKeys() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(50);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            at(1_000);
            assertEquals(List.of(ch('['), ch('x')), feed(ascii("[x")));
            assertEquals(List.of(ch('j')), feed(ascii("j")));
        }

        @Test
        void sequenceAfterEscapeDecodesUnchanged() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(50);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(List.of(key(UP)), feed(ascii("\u001B[A")));
        }

        @Test
        void bracketTypedAloneAfterEscapeArrivesAtTheEscapeTimeout() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(50);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            at(1_000);
            assertEquals(List.of(), feed(ascii("[")));
            assertEquals(Optional.of(Duration.ofMillis(50)), decoder.timeUntilTimeout());
            at(1_049);
            assertEquals(List.of(), decoder.checkTimeout());
            at(1_050);
            assertEquals(List.of(ch('[')), decoder.checkTimeout());
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
        }

        @Test
        void digitsAfterAltBracketArriveAsKeys() {
            at(0);
            assertEquals(List.of(), feed(0x1B, 0x5B));
            at(50);
            assertEquals(List.of(ch('[', ALT)), decoder.checkTimeout());
            assertEquals(List.of(ch('1')), feed(ascii("1")));

            at(100);
            assertEquals(List.of(), feed(0x1B, 0x5B));
            at(150);
            assertEquals(List.of(ch('[', ALT)), decoder.checkTimeout());
            assertEquals(List.of(), feed(ascii("2")));
            at(200);
            assertEquals(List.of(ch('2')), decoder.checkTimeout());
            assertEquals(List.of(ch('3')), feed(ascii("3")));
        }

        @Test
        void textThatOnlyStartsLikeAPasteStartArrivesAsKeys() {
            at(100);
            assertEquals(List.of(), feed(0x1B));
            at(150);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(List.of(ch('['), ch('2'), ch('0'), ch('1'), ch('~')), feed(ascii("[201~")));

            at(200);
            assertEquals(List.of(), feed(0x1B));
            at(250);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(List.of(ch('['), ch('2'), key(ENTER)), feed(ascii("[2\r")));
        }

        @Test
        void doubleEscapeBeforeALatePasteStart() {
            at(0);
            assertEquals(List.of(), feed(0x1B, 0x1B));
            at(50);
            assertEquals(List.of(key(ESCAPE, ALT)), decoder.checkTimeout());
            assertEquals(List.of(new PasteEvent("z")), feed(concat(ascii("[200~z"), END_MARKER)));
        }

        @Test
        void pasteWithPausesAnywhereBelowThePasteTimeoutKeepsItsContentApart() {
            // Property: whatever pauses below the paste timeout fall between the bytes of a paste,
            // at most two of them inside the start marker, its content arrives as exactly one
            // PasteEvent, after nothing but the keys that the start marker resolved to before a
            // pause.
            byte[] start = ascii("\u001B[200~");
            List<InputEvent> markerKeys = List.of(key(ESCAPE), ch('[', ALT), ch('['), ch('2'), ch('0'));
            for (long seed = 1; seed <= 300; seed++) {
                SplittableRandom random = new SplittableRandom(seed);
                byte[] content = ascii("q\r".repeat(random.nextInt(1, 20)));
                byte[] stream = concat(start, content, END_MARKER);
                long[] clock = {0L};
                InputDecoder slow = new InputDecoder(Duration.ofMillis(50), () -> clock[0]);
                List<InputEvent> events = new ArrayList<>();
                int position = 0;
                int markerPauses = 0;
                while (position < stream.length) {
                    int length = Math.min(stream.length - position, random.nextInt(1, 4));
                    events.addAll(slow.feed(stream, position, length));
                    position += length;
                    if (position >= start.length || markerPauses < 2) {
                        markerPauses += position < start.length ? 1 : 0;
                        clock[0] += random.nextLong(0, 9_999) * MS;
                        events.addAll(slow.checkTimeout());
                    }
                }
                List<InputEvent> keys = events.subList(0, events.size() - 1);
                assertEquals(new PasteEvent(new String(content, StandardCharsets.US_ASCII)),
                        events.get(events.size() - 1), "seed " + seed);
                assertEquals(true, keys.size() <= 5 && markerKeys.containsAll(keys), "seed " + seed + ": " + keys);
            }
        }
    }


    /**
     * Tests the bounds of waiting for the late rest of a sequence: typing after Escape or after an
     * unfinished sequence arrives as keys, a third pause gives up, and a broken mouse report is
     * dropped whether or not a pause preceded it.
     *
     * @author Erik Pförtner
     */
    @Nested
    class LateRestBounds {

        @NotNull
        private static final byte[] START = bytes(0x1B, 0x5B, 0x32, 0x30, 0x30, 0x7E);
        @NotNull
        private static final byte[] END_MARKER = bytes(0x1B, 0x5B, 0x32, 0x30, 0x31, 0x7E);

        // Feeds each byte of the text 200 ms after the previous one, polling in between, as a
        // person types.
        @NotNull
        private List<InputEvent> typeSlowly(final long startMillis, @NotNull final String text) {
            byte[] typed = ascii(text);
            List<InputEvent> events = new ArrayList<>();
            for (int i = 0; i < typed.length; i++) {
                at(startMillis + i * 200L);
                events.addAll(decoder.feed(typed, i, 1));
                at(startMillis + i * 200L + 100);
                events.addAll(decoder.checkTimeout());
            }
            return events;
        }

        @Test
        void pasteStartTypedByHandAfterEscapeArrivesAsKeys() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(50);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(List.of(ch('['), ch('2'), ch('0'), ch('0'), ch('~'), ch('a'), ch('b'), key(ENTER)),
                    typeSlowly(1_000, "[200~ab\r"));
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
        }

        @Test
        void mouseReportTypedByHandAfterEscapeArrivesAsKeys() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(50);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(List.of(ch('['), ch('<'), ch('1'), ch(';'), ch('2'), ch(';'), ch('3'), ch('M')),
                    typeSlowly(1_000, "[<1;2;3M"));
        }

        @Test
        void pasteStartWithTwoPausesStillOpensThePaste() {
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(500);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(List.of(), feed(ascii("[")));
            at(1_000);
            assertEquals(List.of(ch('[')), decoder.checkTimeout());
            at(1_500);
            assertEquals(List.of(new PasteEvent("q\r")), feed(concat(ascii("200~q\r"), END_MARKER)));
        }

        @Test
        void aThirdPauseInsideTheStartMarkerGivesUp() {
            // The documented limit: a third pause inside the start marker turns what follows into keys.
            at(0);
            assertEquals(List.of(), feed(0x1B));
            at(500);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(List.of(), feed(ascii("[")));
            at(1_000);
            assertEquals(List.of(ch('[')), decoder.checkTimeout());
            assertEquals(List.of(), feed(ascii("2")));
            at(1_500);
            assertEquals(List.of(ch('2')), decoder.checkTimeout());
            assertEquals(List.of(ch('0'), ch('0'), ch('~'), ch('q')), feed(concat(ascii("00~q"), END_MARKER)));
        }

        @Test
        void typingAfterAnUnfinishedSequenceArrivesAsKeys() {
            at(0);
            assertEquals(List.of(), feed(ascii("\u001B[1;")));
            at(50);
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(List.of(ch('5'), ch(' '), ch('a'), ch('p'), ch('p'), ch('l'), ch('e'), ch('s')),
                    typeSlowly(5_000, "5 apples"));
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
        }

        @Test
        void typingAfterAnUnfinishedOverlongSequenceArrivesAsKeys() {
            at(0);
            assertEquals(List.of(), feed(concat(ascii("\u001B["), ascii("1".repeat(70)))));
            at(50);
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(List.of(ch('1'), ch('2'), ch(' '), ch('3'), ch('4'), ch(','), ch('x')),
                    typeSlowly(5_000, "12 34,x"));
        }

        @Test
        void sequenceWithTwoPausesInItsParametersStillDecodes() {
            // The first pause is waited for silently; the byte held over the second arrives as a key.
            at(0);
            assertEquals(List.of(), feed(ascii("\u001B[1")));
            at(500);
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(List.of(), feed(ascii(";")));
            at(1_000);
            assertEquals(List.of(ch(';')), decoder.checkTimeout());
            assertEquals(List.of(key(UP, CONTROL)), feed(ascii("5A")));
        }

        @Test
        void brokenMouseReportIsDroppedWithOrWithoutAPause() {
            byte[] rest = concat(START, ascii("qq\r"), END_MARKER);
            assertEquals(List.of(new PasteEvent("qq\r")), feed(concat(ascii("\u001B[<35;1"), rest)));

            at(100);
            assertEquals(List.of(), feed(0x1B));
            at(200);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(List.of(new PasteEvent("qq\r")), feed(concat(ascii("[<35;1"), rest)));

            at(300);
            assertEquals(List.of(), feed(0x1B, 0x5B));
            at(400);
            assertEquals(List.of(ch('[', ALT)), decoder.checkTimeout());
            assertEquals(List.of(new PasteEvent("qq\r")), feed(concat(ascii("<35;1"), rest)));

            at(500);
            assertEquals(List.of(), feed(0x1B));
            at(600);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(List.of(), feed(ascii("[<M")));
            assertEquals(List.of(), feed(ascii("\u001B[<M")));
        }
    }


    /**
     * Tests a paste that receives nothing for {@link InputDecoder#PASTE_TIMEOUT}: the text so far
     * arrives, a rest that follows with its end marker is still a paste, and keys that follow
     * arrive as keys at the escape timeout.
     *
     * @author Erik Pförtner
     */
    @Nested
    class StallInsidePaste {

        @NotNull
        private static final byte[] START = bytes(0x1B, 0x5B, 0x32, 0x30, 0x30, 0x7E);
        @NotNull
        private static final byte[] END_MARKER = bytes(0x1B, 0x5B, 0x32, 0x30, 0x31, 0x7E);
        private static final int CHUNK = 1 << 20;

        @Test
        void restAfterThePasteTimeoutIsStillAPaste() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("ab"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("ab")), decoder.checkTimeout());
            at(20_000);
            assertEquals(List.of(new PasteEvent("c\rq")), feed(concat(ascii("c\rq"), END_MARKER)));
            assertEquals(List.of(ch('x')), feed(ascii("x")));
        }

        @Test
        void restInTheFeedThatEndsThePasteIsStillAPaste() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("ab"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("ab"), new PasteEvent("c\rq")),
                    feed(concat(ascii("c\rq"), END_MARKER)));
        }

        @Test
        void restInSeveralReadsWithoutAPauseIsStillAPaste() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("ab"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("ab")), decoder.checkTimeout());
            at(20_000);
            assertEquals(List.of(), feed(ascii("c\r")));
            assertEquals(Optional.of(Duration.ofMillis(50)), decoder.timeUntilTimeout());
            at(20_049);
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(List.of(), feed(ascii("q\u001B[20")));
            at(20_098);
            assertEquals(List.of(new PasteEvent("c\rq")), feed(ascii("1~")));
        }

        @Test
        void keysAfterAnEndedPasteArriveAtTheEscapeTimeout() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("abc"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("abc")), decoder.checkTimeout());
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
            at(12_000);
            assertEquals(List.of(), feed(0x03));
            assertEquals(Optional.of(Duration.ofMillis(50)), decoder.timeUntilTimeout());
            at(12_049);
            assertEquals(List.of(), decoder.checkTimeout());
            at(12_050);
            assertEquals(List.of(ch('c', CONTROL)), decoder.checkTimeout());
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
            assertEquals(List.of(ch('q')), feed(ascii("q")));
        }

        @Test
        void escapeAfterAnEndedPasteArrivesAtTheEscapeTimeout() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("abc"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("abc")), decoder.checkTimeout());
            at(12_000);
            assertEquals(List.of(), feed(0x1B));
            at(12_050);
            assertEquals(List.of(key(ESCAPE)), decoder.checkTimeout());
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
            assertEquals(List.of(key(UP)), feed(ascii("\u001B[A")));
        }

        @Test
        void heldKeysAreDecodedInOrder() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("a"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("a")), decoder.checkTimeout());
            assertEquals(List.of(), feed(ascii("q\u001B[A\r")));
            at(10_050);
            assertEquals(List.of(ch('q'), key(UP), key(ENTER)), decoder.checkTimeout());
        }

        @Test
        void aNewPasteAfterAnEndedPasteIsItsOwnPaste() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("a"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("a")), decoder.checkTimeout());
            at(30_000);
            assertEquals(List.of(new PasteEvent("new")), feed(concat(START, ascii("new"), END_MARKER)));
        }

        @Test
        void restThatPausesAgainForTheEscapeTimeoutArrivesAsKeys() {
            // The documented limit: after the paste timeout, the rest must arrive without a pause
            // of the escape timeout.
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("a"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("a")), decoder.checkTimeout());
            assertEquals(List.of(), feed(ascii("b")));
            at(10_050);
            assertEquals(List.of(ch('b')), decoder.checkTimeout());
        }

        @Test
        void restOfMoreThanOneChunkIsAPasteAgain() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("a"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("a")), decoder.checkTimeout());
            byte[] rest = new byte[CHUNK + 1];
            Arrays.fill(rest, (byte) 'r');
            assertEquals(List.of(new PasteEvent("r".repeat(CHUNK))), feed(rest));
            assertEquals(Optional.of(Duration.ofSeconds(10)), decoder.timeUntilTimeout());
            at(19_999);
            assertEquals(List.of(new PasteEvent("rs")), feed(concat(ascii("s"), END_MARKER)));
        }

        @Test
        void keysThatKeepComingAfterAnEndedPasteArriveWithinOneSecond() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("a"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("a")), decoder.checkTimeout());
            // Key repeat: a j every 30 ms, never a pause of the escape timeout.
            for (int i = 0; i < 34; i++) {
                at(10_000 + 30L * i);
                assertEquals(List.of(), decoder.checkTimeout(), "repeat " + i);
                assertEquals(List.of(), feed(ascii("j")), "repeat " + i);
            }
            assertEquals(Optional.of(Duration.ofMillis(10)), decoder.timeUntilTimeout());
            at(11_000);
            assertEquals(Collections.nCopies(34, ch('j')), decoder.checkTimeout());
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
            at(11_020);
            assertEquals(List.of(ch('j')), feed(ascii("j")));
        }

        @Test
        void keyJustBeforeANewPasteIsAKey() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("a"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("a")), decoder.checkTimeout());
            at(20_000);
            assertEquals(List.of(ch('x'), new PasteEvent("p")),
                    feed(concat(ascii("x"), START, ascii("p"), END_MARKER)));
        }

        @Test
        void endMarkerAloneAfterAnEndedPasteAddsNoEvent() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("a"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("a")), feed(END_MARKER));
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
        }

        @Test
        void oneCheckFarInTheFutureResolvesEverythingHeld() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("a"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("a")), decoder.checkTimeout());
            assertEquals(List.of(), feed(concat(START, ascii("b"))));
            at(100_000);
            assertEquals(List.of(new PasteEvent("b")), decoder.checkTimeout());
            assertEquals(List.of(), decoder.checkTimeout());
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());

            at(200_000);
            assertEquals(List.of(ch('x')), feed(concat(ascii("x"), START, ascii("c"))));
            at(300_000);
            assertEquals(List.of(new PasteEvent("c")), decoder.checkTimeout());
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
        }
    }


    /**
     * Tests the bounds of a paste: the paste timeout as the way out of a paste without end
     * marker, and the delivery of long pastes in parts of at most 1 MiB.
     *
     * @author Erik Pförtner
     */
    @Nested
    class PasteBounds {

        @NotNull
        private static final byte[] START = bytes(0x1B, 0x5B, 0x32, 0x30, 0x30, 0x7E);
        @NotNull
        private static final byte[] END_MARKER = bytes(0x1B, 0x5B, 0x32, 0x30, 0x31, 0x7E);
        private static final int CHUNK = 1 << 20;

        @Test
        void pasteTimeoutIsTenSeconds() {
            assertEquals(Duration.ofSeconds(10), InputDecoder.PASTE_TIMEOUT);
        }

        @Test
        void unfinishedPasteEndsAfterThePasteTimeoutAndKeysWorkAgain() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("abc"))));
            at(5_000);
            assertEquals(List.of(), feed(0x03));
            at(14_999);
            assertEquals(List.of(), decoder.checkTimeout());
            at(15_000);
            assertEquals(List.of(new PasteEvent("abc\u0003")), decoder.checkTimeout());
            assertEquals(Optional.empty(), decoder.timeUntilTimeout());
            assertEquals(List.of(), feed(0x03));
            at(15_050);
            assertEquals(List.of(ch('c', CONTROL)), decoder.checkTimeout());
            assertEquals(List.of(ch('c', CONTROL)), feed(0x03));
        }

        @Test
        void expiredPasteIsEndedBeforeTheNextBytesAreDecoded() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("p"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("p")), feed(ascii("q")));
            at(10_050);
            assertEquals(List.of(ch('q')), decoder.checkTimeout());
        }

        @Test
        void heldBackMarkerPrefixBelongsToTheContentAtTheTimeout() {
            at(0);
            assertEquals(List.of(), feed(concat(START, ascii("x\u001B[20"))));
            at(10_000);
            assertEquals(List.of(new PasteEvent("x\u001B[20")), decoder.checkTimeout());
            assertEquals(List.of(), feed(ascii("1~")));
            at(10_050);
            assertEquals(List.of(ch('1'), ch('~')), decoder.checkTimeout());
        }

        @Test
        void pasteOfExactlyOneChunkIsOneEvent() {
            byte[] content = new byte[CHUNK];
            Arrays.fill(content, (byte) 'a');
            List<InputEvent> events = feed(concat(START, content, END_MARKER));
            assertEquals(List.of(new PasteEvent("a".repeat(CHUNK))), events);
        }

        @Test
        void longPasteArrivesInPartsOfOneMebibyte() {
            byte[] content = new byte[2 * CHUNK + 5];
            Arrays.fill(content, (byte) 'b');
            List<InputEvent> events = feed(concat(START, content, END_MARKER));
            assertEquals(List.of(new PasteEvent("b".repeat(CHUNK)), new PasteEvent("b".repeat(CHUNK)),
                    new PasteEvent("bbbbb")), events);
        }

        @Test
        void partsAreCutBeforeAnIncompleteCharacter() {
            // "\u20AC" is E2 82 AC: the chunk limit falls after its first byte.
            byte[] content = concat(ascii("a".repeat(CHUNK - 1)), bytes(0xE2, 0x82, 0xAC), ascii("z"));
            List<InputEvent> events = feed(concat(START, content, END_MARKER));
            assertEquals(List.of(new PasteEvent("a".repeat(CHUNK - 1)), new PasteEvent("\u20ACz")), events);
        }

        @Test
        void partsTogetherHoldTheTextOfTheWholePaste() {
            // Property: for random content, the parts decode to the same text as the whole.
            for (long seed = 1; seed <= 6; seed++) {
                SplittableRandom random = new SplittableRandom(seed);
                byte[] content = new byte[CHUNK + random.nextInt(0, 2 * CHUNK)];
                for (int i = 0; i < content.length; i++) {
                    // No ESC, so that the content cannot hold the end marker.
                    int b = random.nextInt(0, 255);
                    content[i] = (byte) (b >= 0x1B ? b + 1 : b);
                }
                decoder = new InputDecoder(Duration.ofMillis(50), () -> now[0]);
                List<InputEvent> events = feed(concat(START, content, END_MARKER));
                StringBuilder text = new StringBuilder();
                for (InputEvent event : events) {
                    text.append(assertInstanceOf(PasteEvent.class, event, "seed " + seed).text());
                }
                assertEquals(Utf8Decoder.decode(content, 0, content.length), text.toString(), "seed " + seed);
                assertEquals(true, events.size() >= 2, "seed " + seed);
            }
        }

        @Test
        void pasteWithPausesShorterThanThePasteTimeoutIsNeverDecodedAsKeys() {
            // Property: content without the end marker, sent in random pieces with random pauses
            // below the paste timeout, arrives as exactly one paste. Pauses are allowed anywhere
            // except directly after ESC and after ESC [, where they are the keys Escape and Alt+[,
            // and at most once inside the rest of the start marker, where a second pause makes the
            // bytes before it keys.
            for (long seed = 1; seed <= 300; seed++) {
                SplittableRandom random = new SplittableRandom(seed);
                byte[] content = new byte[random.nextInt(0, 200)];
                for (int i = 0; i < content.length; i++) {
                    content[i] = (byte) random.nextInt(0, 256);
                }
                if (indexOf(content, END_MARKER) >= 0 || (content.length > 0 && content[content.length - 1] == 0x1B)) {
                    continue;
                }
                byte[] stream = concat(START, content, END_MARKER);
                long[] clock = {0L};
                InputDecoder slow = new InputDecoder(Duration.ofMillis(50), () -> clock[0]);
                List<InputEvent> events = new ArrayList<>();
                int position = 0;
                boolean markerPaused = false;
                while (position < stream.length) {
                    int length = Math.min(stream.length - position, random.nextInt(1, 8));
                    events.addAll(slow.feed(stream, position, length));
                    position += length;
                    if (position >= START.length || (position > 2 && !markerPaused)) {
                        markerPaused |= position < START.length;
                        clock[0] += random.nextLong(0, 9_999) * MS;
                        events.addAll(slow.checkTimeout());
                    }
                }
                assertEquals(List.of(new PasteEvent(Utf8Decoder.decode(content, 0, content.length))), events,
                        "seed " + seed);
            }
        }

        @Contract(pure = true)
        private static int indexOf(@NotNull final byte[] haystack, @NotNull final byte[] needle) {
            outer:
            for (int i = 0; i + needle.length <= haystack.length; i++) {
                for (int j = 0; j < needle.length; j++) {
                    if (haystack[i + j] != needle[j]) {
                        continue outer;
                    }
                }
                return i;
            }
            return -1;
        }
    }


    @Test
    void anySplitOfCorpusYieldsSameEvents() {
        @SuppressWarnings("ArrayRecordComponent")
        record Piece(@NotNull byte[] bytes, @NotNull List<InputEvent> events) {
        }
        List<Piece> pieces = List.of(
                new Piece(ascii("a"), List.of(ch('a'))),
                new Piece(bytes(0x0D), List.of(key(ENTER))),
                new Piece(bytes(0x03), List.of(ch('c', CONTROL))),
                new Piece(bytes(0x1B, 0x5B, 0x41), List.of(key(UP))),
                new Piece(bytes(0x1B, 0x4F, 0x50), List.of(fn(1))),
                new Piece(bytes(0x1B, 0x5B, 0x31, 0x3B, 0x35, 0x43), List.of(key(RIGHT, CONTROL))),
                new Piece(bytes(0x1B, 0x5B, 0x33, 0x7E), List.of(key(DELETE))),
                new Piece(bytes(0x1B, 0x5B, 0x31, 0x35, 0x3B, 0x32, 0x7E), List.of(fn(5, SHIFT))),
                new Piece(bytes(0x1B, 0x5B, 0x5A), List.of(key(TAB, SHIFT))),
                new Piece(bytes(0x1B, 0x61), List.of(ch('a', ALT))),
                new Piece(bytes(0x1B, 0x1B, 0x5B, 0x41), List.of(key(UP, ALT))),
                new Piece(bytes(0xC3, 0xA4), List.of(ch(0xE4))),
                new Piece(bytes(0xF0, 0x9F, 0x98, 0x80), List.of(ch(0x1F600))),
                new Piece(bytes(0x1B, 0xC3, 0xA4), List.of(ch(0xE4, ALT))),
                new Piece(bytes(0xC3, 0x41), List.of(ch(0xFFFD), ch('A'))),
                new Piece(bytes(0xED, 0xA0, 0x80), List.of(ch(0xFFFD), ch(0xFFFD), ch(0xFFFD))),
                new Piece(ascii("\u001B[<0;10;5M"),
                        List.of(mouse(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, 9, 4))),
                new Piece(ascii("\u001B[<0;10;5m"),
                        List.of(mouse(MouseEvent.Action.RELEASE, MouseEvent.Button.LEFT, 9, 4))),
                new Piece(ascii("\u001B[<65;1;1M"),
                        List.of(mouse(MouseEvent.Action.SCROLL_DOWN, MouseEvent.Button.NONE, 0, 0))),
                new Piece(ascii("\u001B[<35;2;3M"),
                        List.of(mouse(MouseEvent.Action.MOVE, MouseEvent.Button.NONE, 1, 2))),
                new Piece(concat(ascii("\u001B[200~hi\r\u001B[A"), bytes(0xC3, 0xA4), ascii("\u001B[201~")),
                        List.of(new PasteEvent("hi\r\u001B[A\u00E4"))),
                new Piece(bytes(0x1B, 0x5B, 0x49), List.of()),
                new Piece(bytes(0x1B, 0x5B, 0x31, 0x0D), List.of(key(ENTER))),
                new Piece(bytes(0x1B, 0x4F, 0x35), List.of(ch('O', ALT), ch('5'))),
                new Piece(ascii("\u001B\u001B[<0;1;1M"),
                        List.of(key(ESCAPE), mouse(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, 0, 0))),
                new Piece(bytes(0x1B, 0x5B, 0x32, 0x34, 0x3B, 0x33, 0x7E), List.of(fn(12, ALT))),
                new Piece(bytes(0x7F), List.of(key(BACKSPACE))),
                new Piece(ascii("\u001B[<0;;1M"), List.of()),
                new Piece(bytes(0xE2, 0x82, 0xAC), List.of(ch(0x20AC))),
                new Piece(bytes(0x1B, 0x5B, 0x5B, 0x41), List.of(fn(1))),
                new Piece(bytes(0x1B, 0x5B, 0x5B, 0x45), List.of(fn(5))),
                new Piece(bytes(0x1B, 0x5B, 0x5B, 0x5A), List.of()),
                new Piece(bytes(0x1B, 0x1B, 0x61), List.of(key(ESCAPE, ALT), ch('a'))),
                new Piece(bytes(0x1B, 0x5B, 0x1B, 0x5B, 0x42), List.of(ch('[', ALT), key(DOWN))),
                new Piece(ascii("z"), List.of(ch('z'))));

        ByteArrayOutputStream corpusBytes = new ByteArrayOutputStream();
        List<InputEvent> expected = new ArrayList<>();
        for (Piece piece : pieces) {
            corpusBytes.writeBytes(piece.bytes());
            expected.addAll(piece.events());
        }
        byte[] corpus = corpusBytes.toByteArray();

        assertEquals(expected, new InputDecoder(Duration.ofMillis(50), () -> 0L).feed(corpus, 0, corpus.length));

        for (int split = 0; split <= corpus.length; split++) {
            InputDecoder splitDecoder = new InputDecoder(Duration.ofMillis(50), () -> 0L);
            List<InputEvent> events = new ArrayList<>(splitDecoder.feed(corpus, 0, split));
            events.addAll(splitDecoder.feed(corpus, split, corpus.length - split));
            assertEquals(expected, events, "split " + split);
        }

        InputDecoder single = new InputDecoder(Duration.ofMillis(50), () -> 0L);
        List<InputEvent> events = new ArrayList<>();
        for (int i = 0; i < corpus.length; i++) {
            events.addAll(single.feed(corpus, i, 1));
        }
        assertEquals(expected, events);
    }
}

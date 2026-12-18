package de.splatgames.aether.tui.terminal.internal.posix;

import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.regex.Pattern;
import java.lang.foreign.MemoryLayout.PathElement;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG_UNALIGNED;
import static java.lang.foreign.ValueLayout.JAVA_SHORT_UNALIGNED;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link DarwinTermios} on heap segments, without native code, so they run on any host:
 * the header-derived layouts and constants, the raw-mode transformation against byte vectors
 * computed from Apple Libc {@code cfmakeraw}, the raw-mode check, and the argument checks of every
 * segment accessor.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
class DarwinTermiosTest {

    @NotNull
    private static final Pattern SPACES = Pattern.compile(" +");

    @NotNull
    private static final DarwinTermios ABI = DarwinTermios.INSTANCE;

    @NotNull
    private static final String CFMAKERAW_ZEROS =
            "01 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 0b 00 00 00 00 00 00 "
                    + "00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 "
                    + "01 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00 00";

    @NotNull
    private static final String CFMAKERAW_ONES =
            "01 d8 ff ff ff ff ff ff fe ff ff ff ff ff ff ff ff ef ff ff ff ff ff ff "
                    + "61 fa bf 5f 00 00 00 00 ff ff ff ff ff ff ff ff ff ff ff ff ff ff ff ff "
                    + "01 00 ff ff ff ff ff ff ff ff ff ff ff ff ff ff ff ff ff ff ff ff ff ff";

    @NotNull
    private static final String CFMAKERAW_INDEX =
            "01 00 02 03 04 05 06 07 08 09 0a 0b 0c 0d 0e 0f 10 0b 12 13 14 15 16 17 "
                    + "00 18 1a 1b 00 00 00 00 20 21 22 23 24 25 26 27 28 29 2a 2b 2c 2d 2e 2f "
                    + "01 00 32 33 34 35 36 37 38 39 3a 3b 3c 3d 3e 3f 40 41 42 43 44 45 46 47";

    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static byte[] hex(@NotNull final String spaced) {
        final String[] parts = SPACES.split(spaced.trim(), -1);
        final byte[] bytes = new byte[parts.length];
        for (int i = 0; i < parts.length; i++) {
            bytes[i] = (byte) Integer.parseInt(parts[i], 16);
        }
        return bytes;
    }

    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    static byte[] filled(final int length, final int value) {
        final byte[] bytes = new byte[length];
        Arrays.fill(bytes, (byte) value);
        return bytes;
    }

    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static byte[] indexPattern(final int length) {
        final byte[] bytes = new byte[length];
        for (int i = 0; i < length; i++) {
            bytes[i] = (byte) i;
        }
        return bytes;
    }

    @Contract(value = "-> new", pure = true)
    @NotNull
    static byte[] cfmakerawZeros() {
        return hex(CFMAKERAW_ZEROS);
    }

    @Contract(value = "-> new", pure = true)
    @NotNull
    static byte[] cfmakerawOnes() {
        return hex(CFMAKERAW_ONES);
    }

    @Contract(value = "-> new", pure = true)
    @NotNull
    static byte[] cfmakerawIndex() {
        return hex(CFMAKERAW_INDEX);
    }

    @Contract(value = "_ -> new", pure = true)
    @NotNull
    private static byte[] makeRaw(@NotNull final byte[] input) {
        final MemorySegment termios = MemorySegment.ofArray(input.clone());
        ABI.makeRaw(termios);
        return termios.toArray(JAVA_BYTE);
    }

    @Contract(pure = true)
    private static long offset(@NotNull final StructLayout layout, @NotNull final String name) {
        return layout.byteOffset(PathElement.groupElement(name));
    }

    @Test
    void layoutSizeAndOffsetsMatchHeaderDerivedValues() {
        final StructLayout termios = ABI.termiosLayout();
        assertEquals(72, termios.byteSize());
        assertEquals(8, termios.byteAlignment());
        assertEquals(0, offset(termios, "c_iflag"));
        assertEquals(8, offset(termios, "c_oflag"));
        assertEquals(16, offset(termios, "c_cflag"));
        assertEquals(24, offset(termios, "c_lflag"));
        assertEquals(32, offset(termios, "c_cc"));
        assertEquals(56, offset(termios, "c_ispeed"));
        assertEquals(64, offset(termios, "c_ospeed"));

        final StructLayout winsize = ABI.winsizeLayout();
        assertEquals(8, winsize.byteSize());
        assertEquals(0, offset(winsize, "ws_row"));
        assertEquals(2, offset(winsize, "ws_col"));

        final StructLayout pollfd = ABI.pollfdLayout();
        assertEquals(8, pollfd.byteSize());
        assertEquals(0, offset(pollfd, "fd"));
        assertEquals(4, offset(pollfd, "events"));
        assertEquals(6, offset(pollfd, "revents"));
    }

    @Test
    void constantsMatchHeaders() {
        assertEquals(0, ABI.tcsaNow());
        assertEquals(0x40087468L, ABI.tiocgwinsz());
        assertEquals(0, ABI.tiocgwinsz() >>> 32);
        assertEquals(JAVA_INT, ABI.nfdsLayout());
        assertEquals(0x1, ABI.pollIn());
        assertEquals(0x4, ABI.pollOut());
        assertEquals(0x8, ABI.pollErr());
        assertEquals(0x10, ABI.pollHup());
        assertEquals(0x20, ABI.pollNval());
        assertEquals(4, ABI.eintr());
        assertEquals(35, ABI.eagain());
    }

    @Test
    void makeRawFromZerosMatchesDarwinCfmakeraw() {
        assertArrayEquals(cfmakerawZeros(), makeRaw(new byte[72]));
    }

    @Test
    void makeRawFromOnesMatchesDarwinCfmakeraw() {
        assertArrayEquals(cfmakerawOnes(), makeRaw(filled(72, 0xFF)));
    }

    @Test
    void makeRawFromIndexPatternMatchesDarwinCfmakeraw() {
        assertArrayEquals(cfmakerawIndex(), makeRaw(indexPattern(72)));
    }

    @Test
    void makeRawClearsUpperHalfOfLflagOnly() {
        final byte[] after = makeRaw(filled(72, 0xFF));
        for (int i = 28; i < 32; i++) {
            assertEquals(0, after[i], "c_lflag byte " + i);
        }
        for (final int start : new int[] {0, 8, 16}) {
            for (int i = start + 4; i < start + 8; i++) {
                assertEquals((byte) 0xFF, after[i], "flag byte " + i);
            }
        }
        assertEquals(0x5FBFFA61L, MemorySegment.ofArray(after).get(JAVA_LONG_UNALIGNED, 24));
    }

    @Test
    void makeRawLeavesControlCharactersPaddingAndSpeedsUntouched() {
        final byte[] original = new byte[72];
        for (int i = 0; i < original.length; i++) {
            original[i] = (byte) (0x80 + i);
        }
        final byte[] after = makeRaw(original);
        for (int i = 32; i < 72; i++) {
            if (i == 48 || i == 49) {
                continue;
            }
            assertEquals(original[i], after[i], "byte " + i);
        }
        assertEquals(1, after[48]);
        assertEquals(0, after[49]);
    }

    @Test
    void isRawTrueAfterMakeRaw() {
        final MemorySegment termios = MemorySegment.ofArray(filled(72, 0x5A));
        assertFalse(ABI.isRaw(termios));
        ABI.makeRaw(termios);
        assertTrue(ABI.isRaw(termios));
    }

    @NotNull
    static Stream<Arguments> disturbances() {
        return Stream.of(
                change("IGNBRK cleared", s -> andLong(s, 0, ~0x1L)),
                change("BRKINT", s -> orLong(s, 0, 0x2L)),
                change("IGNPAR", s -> orLong(s, 0, 0x4L)),
                change("PARMRK", s -> orLong(s, 0, 0x8L)),
                change("INPCK", s -> orLong(s, 0, 0x10L)),
                change("ISTRIP", s -> orLong(s, 0, 0x20L)),
                change("INLCR", s -> orLong(s, 0, 0x40L)),
                change("IGNCR", s -> orLong(s, 0, 0x80L)),
                change("ICRNL", s -> orLong(s, 0, 0x100L)),
                change("IXON", s -> orLong(s, 0, 0x200L)),
                change("IXOFF", s -> orLong(s, 0, 0x400L)),
                change("IMAXBEL", s -> orLong(s, 0, 0x2000L)),
                change("OPOST", s -> orLong(s, 8, 0x1L)),
                change("PARENB", s -> orLong(s, 16, 0x1000L)),
                change("CS7", s -> s.set(JAVA_LONG_UNALIGNED, 16,
                        (s.get(JAVA_LONG_UNALIGNED, 16) & ~0x300L) | 0x200L)),
                change("CREAD cleared", s -> andLong(s, 16, ~0x800L)),
                change("ECHOE", s -> orLong(s, 24, 0x2L)),
                change("ECHOK", s -> orLong(s, 24, 0x4L)),
                change("ECHO", s -> orLong(s, 24, 0x8L)),
                change("ECHONL", s -> orLong(s, 24, 0x10L)),
                change("ISIG", s -> orLong(s, 24, 0x80L)),
                change("ICANON", s -> orLong(s, 24, 0x100L)),
                change("IEXTEN", s -> orLong(s, 24, 0x400L)),
                change("TOSTOP", s -> orLong(s, 24, 0x400000L)),
                change("NOFLSH", s -> orLong(s, 24, 0x80000000L)),
                change("VMIN=0", s -> s.set(JAVA_BYTE, 48, (byte) 0)),
                change("VTIME=1", s -> s.set(JAVA_BYTE, 49, (byte) 1)));
    }

    @NotNull
    static Stream<Arguments> ignoredChanges() {
        return Stream.of(
                change("PENDIN", s -> orLong(s, 24, 0x20000000L)),
                change("c_lflag upper half", s -> orLong(s, 24, 0xFFFFFFFF00000000L)),
                change("IXANY", s -> orLong(s, 0, 0x800L)),
                change("IUTF8", s -> orLong(s, 0, 0x4000L)),
                change("ONLCR", s -> orLong(s, 8, 0x2L)),
                change("ECHOKE", s -> orLong(s, 24, 0x1L)),
                change("ECHOCTL", s -> orLong(s, 24, 0x40L)),
                change("EXTPROC", s -> orLong(s, 24, 0x800L)),
                change("HUPCL", s -> orLong(s, 16, 0x4000L)),
                change("CLOCAL", s -> orLong(s, 16, 0x8000L)));
    }

    @NotNull
    private static Arguments change(@NotNull final String name,
                                    @NotNull final Consumer<MemorySegment> change) {
        return Arguments.of(Named.of(name, change));
    }

    private static void orLong(@NotNull final MemorySegment segment, final long offset, final long bits) {
        segment.set(JAVA_LONG_UNALIGNED, offset, segment.get(JAVA_LONG_UNALIGNED, offset) | bits);
    }

    private static void andLong(@NotNull final MemorySegment segment, final long offset, final long mask) {
        segment.set(JAVA_LONG_UNALIGNED, offset, segment.get(JAVA_LONG_UNALIGNED, offset) & mask);
    }

    @ParameterizedTest
    @MethodSource("disturbances")
    void isRawFalseWhenAnyRawSettingDisturbed(@NotNull final Consumer<MemorySegment> change) {
        final MemorySegment termios = MemorySegment.ofArray(new byte[72]);
        ABI.makeRaw(termios);
        assertTrue(ABI.isRaw(termios));
        change.accept(termios);
        assertFalse(ABI.isRaw(termios));
    }

    @ParameterizedTest
    @MethodSource("ignoredChanges")
    void isRawIgnoresPendinUpperLflagBitsAndUntouchedFlags(@NotNull final Consumer<MemorySegment> change) {
        final MemorySegment termios = MemorySegment.ofArray(new byte[72]);
        ABI.makeRaw(termios);
        change.accept(termios);
        assertTrue(ABI.isRaw(termios));
    }

    @Test
    void worksOnHeapSliceWithOffset() {
        final MemorySegment termios = MemorySegment.ofArray(new byte[73]).asSlice(1);
        ABI.makeRaw(termios);
        assertTrue(ABI.isRaw(termios));
        assertArrayEquals(cfmakerawZeros(), termios.toArray(JAVA_BYTE));

        final MemorySegment winsize = MemorySegment.ofArray(new byte[9]).asSlice(1);
        winsize.set(JAVA_SHORT_UNALIGNED, 0, (short) 24);
        winsize.set(JAVA_SHORT_UNALIGNED, 2, (short) 80);
        assertEquals(new TerminalSize(24, 80), ABI.readWinsize(winsize));

        final MemorySegment pollfd = MemorySegment.ofArray(new byte[9]).asSlice(1);
        ABI.setPollFd(pollfd, 3, 1);
        assertArrayEquals(new byte[] {3, 0, 0, 0, 1, 0, 0, 0}, pollfd.toArray(JAVA_BYTE));
    }

    @Test
    void seventyTwoByteSegmentAccepted() {
        final MemorySegment termios = MemorySegment.ofArray(new byte[72]);
        ABI.makeRaw(termios);
        assertTrue(ABI.isRaw(termios));
    }

    @Test
    void tooSmallSegmentRejectedAndUntouched() {
        final MemorySegment small = MemorySegment.ofArray(new byte[71]);
        assertEquals("termios must be at least 72 bytes: 71",
                assertThrows(IllegalArgumentException.class, () -> ABI.makeRaw(small)).getMessage());
        assertEquals("termios must be at least 72 bytes: 71",
                assertThrows(IllegalArgumentException.class, () -> ABI.isRaw(small)).getMessage());
        assertArrayEquals(new byte[71], small.toArray(JAVA_BYTE));

        final MemorySegment seven = MemorySegment.ofArray(new byte[7]);
        assertEquals("winsize must be at least 8 bytes: 7",
                assertThrows(IllegalArgumentException.class, () -> ABI.readWinsize(seven)).getMessage());
        assertEquals("pollfd must be at least 8 bytes: 7",
                assertThrows(IllegalArgumentException.class, () -> ABI.setPollFd(seven, 0, 1)).getMessage());
        assertEquals("pollfd must be at least 8 bytes: 7",
                assertThrows(IllegalArgumentException.class, () -> ABI.readRevents(seven)).getMessage());
        assertArrayEquals(new byte[7], seven.toArray(JAVA_BYTE));
    }

    @Test
    void nullSegmentRejected() {
        assertEquals("termios", assertThrows(NullPointerException.class, () -> ABI.makeRaw(null)).getMessage());
        assertEquals("termios", assertThrows(NullPointerException.class, () -> ABI.isRaw(null)).getMessage());
        assertEquals("winsize",
                assertThrows(NullPointerException.class, () -> ABI.readWinsize(null)).getMessage());
        assertEquals("pollfd",
                assertThrows(NullPointerException.class, () -> ABI.setPollFd(null, 0, 1)).getMessage());
        assertEquals("pollfd",
                assertThrows(NullPointerException.class, () -> ABI.readRevents(null)).getMessage());
    }

    @Test
    void readWinsizeMasksUnsigned() {
        final MemorySegment winsize = MemorySegment.ofArray(
                new byte[] {(byte) 0xFF, (byte) 0xFF, 0x00, (byte) 0x80, 0, 0, 0, 0});
        assertEquals(new TerminalSize(65535, 32768), ABI.readWinsize(winsize));
    }

    @Test
    void setPollFdAndReadReventsRoundTrip() {
        final MemorySegment pollfd = MemorySegment.ofArray(filled(8, 0xEE));
        ABI.setPollFd(pollfd, 7, 0x0005);
        assertArrayEquals(new byte[] {7, 0, 0, 0, 5, 0, 0, 0}, pollfd.toArray(JAVA_BYTE));
        assertEquals(0, ABI.readRevents(pollfd));
        pollfd.set(JAVA_BYTE, 6, (byte) 0x19);
        assertEquals(0x19, ABI.readRevents(pollfd));
    }

    @Test
    void readReventsMasksHighBit() {
        final MemorySegment pollfd = MemorySegment.ofArray(new byte[] {0, 0, 0, 0, 0, 0, 0x01, (byte) 0x80});
        assertEquals(0x8001, ABI.readRevents(pollfd));
    }

    @Test
    void setPollFdRejectsEventsOutOfRange() {
        final MemorySegment pollfd = MemorySegment.ofArray(new byte[8]);
        assertEquals("events must be in 0..0xFFFF: -1",
                assertThrows(IllegalArgumentException.class, () -> ABI.setPollFd(pollfd, 9, -1)).getMessage());
        assertEquals("events must be in 0..0xFFFF: 65536",
                assertThrows(IllegalArgumentException.class, () -> ABI.setPollFd(pollfd, 9, 0x10000)).getMessage());
        assertArrayEquals(new byte[8], pollfd.toArray(JAVA_BYTE));
        ABI.setPollFd(pollfd, 0, 0xFFFF);
        assertArrayEquals(new byte[] {0, 0, 0, 0, (byte) 0xFF, (byte) 0xFF, 0, 0}, pollfd.toArray(JAVA_BYTE));
    }
}

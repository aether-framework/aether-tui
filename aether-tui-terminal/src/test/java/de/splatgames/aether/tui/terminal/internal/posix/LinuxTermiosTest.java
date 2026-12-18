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

import java.lang.foreign.Arena;
import java.lang.foreign.MemoryLayout.PathElement;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.StructLayout;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT_UNALIGNED;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT_UNALIGNED;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Tests of {@link LinuxTermios}: the measured layouts and constants, the raw-mode transformation
 * against hand-built bytes and against the real glibc {@code cfmakeraw}, the raw-mode check, and
 * the argument checks of every segment accessor.
 *
 * <p>Everything except the {@code cfmakeraw} comparison runs on heap segments without native
 * code.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
class LinuxTermiosTest {

    @NotNull
    private static final LinuxTermios ABI = LinuxTermios.INSTANCE;

    @NotNull
    private static MemorySegment heapTermios(final int fill) {
        final byte[] bytes = new byte[60];
        Arrays.fill(bytes, (byte) fill);
        return MemorySegment.ofArray(bytes);
    }

    @Contract(pure = true)
    private static long offset(@NotNull final StructLayout layout, @NotNull final String name) {
        return layout.byteOffset(PathElement.groupElement(name));
    }

    @Test
    void layoutSizeAndOffsetsMatchMeasuredValues() {
        final StructLayout termios = ABI.termiosLayout();
        assertEquals(60, termios.byteSize());
        assertEquals(4, termios.byteAlignment());
        assertEquals(0, offset(termios, "c_iflag"));
        assertEquals(4, offset(termios, "c_oflag"));
        assertEquals(8, offset(termios, "c_cflag"));
        assertEquals(12, offset(termios, "c_lflag"));
        assertEquals(16, offset(termios, "c_line"));
        assertEquals(17, offset(termios, "c_cc"));
        assertEquals(52, offset(termios, "c_ispeed"));
        assertEquals(56, offset(termios, "c_ospeed"));

        final StructLayout winsize = ABI.winsizeLayout();
        assertEquals(8, winsize.byteSize());
        assertEquals(0, offset(winsize, "ws_row"));
        assertEquals(2, offset(winsize, "ws_col"));

        final StructLayout pollfd = ABI.pollfdLayout();
        assertEquals(8, pollfd.byteSize());
        assertEquals(0, offset(pollfd, "fd"));
        assertEquals(4, offset(pollfd, "events"));
        assertEquals(6, offset(pollfd, "revents"));

        assertEquals(JAVA_LONG, ABI.nfdsLayout());
        assertEquals(0, ABI.tcsaNow());
        assertEquals(0x5413L, ABI.tiocgwinsz());
        assertEquals(0x1, ABI.pollIn());
        assertEquals(0x4, ABI.pollOut());
        assertEquals(0x8, ABI.pollErr());
        assertEquals(0x10, ABI.pollHup());
        assertEquals(0x20, ABI.pollNval());
        assertEquals(4, ABI.eintr());
        assertEquals(11, ABI.eagain());
    }

    @Test
    void makeRawFromAllOnesYieldsMeasuredFlags() {
        final MemorySegment termios = heapTermios(0xFF);
        ABI.makeRaw(termios);
        assertEquals(0xfffffa14, termios.get(JAVA_INT_UNALIGNED, 0));
        assertEquals(0xfffffffe, termios.get(JAVA_INT_UNALIGNED, 4));
        assertEquals(0xfffffeff, termios.get(JAVA_INT_UNALIGNED, 8));
        assertEquals(0xffff7fb4, termios.get(JAVA_INT_UNALIGNED, 12));
        assertEquals(1, termios.get(JAVA_BYTE, 17 + 6));
        assertEquals(0, termios.get(JAVA_BYTE, 17 + 5));
    }

    @Test
    void makeRawFromZeroSetsCs8AndVmin() {
        final MemorySegment termios = heapTermios(0x00);
        ABI.makeRaw(termios);
        final byte[] expected = new byte[60];
        expected[8] = 0x30;
        expected[17 + 6] = 1;
        assertArrayEquals(expected, termios.toArray(JAVA_BYTE));
    }

    @Test
    void makeRawLeavesLineCcPaddingAndSpeedsUntouched() {
        final byte[] original = new byte[60];
        for (int i = 0; i < original.length; i++) {
            original[i] = (byte) (0x80 + i);
        }
        final MemorySegment termios = MemorySegment.ofArray(original.clone());
        ABI.makeRaw(termios);
        final byte[] after = termios.toArray(JAVA_BYTE);
        for (int i = 16; i < 60; i++) {
            if (i == 17 + 5 || i == 17 + 6) {
                continue;
            }
            assertEquals(original[i], after[i], "byte " + i);
        }
        assertEquals(0, after[17 + 5]);
        assertEquals(1, after[17 + 6]);
    }

    @Test
    void isRawTrueAfterMakeRaw() {
        final MemorySegment termios = heapTermios(0x5A);
        assertFalse(ABI.isRaw(termios));
        ABI.makeRaw(termios);
        assertTrue(ABI.isRaw(termios));
    }

    /**
     * Supplies one named change per raw-mode setting, each undoing exactly one thing
     * {@code makeRaw} establishes.
     *
     * @return a new stream of named single-argument {@link Consumer} arguments
     */
    @NotNull
    static Stream<Arguments> disturbances() {
        return Stream.of(
                disturbance("IGNBRK", s -> orInt(s, 0, 0x1)),
                disturbance("BRKINT", s -> orInt(s, 0, 0x2)),
                disturbance("PARMRK", s -> orInt(s, 0, 0x8)),
                disturbance("ISTRIP", s -> orInt(s, 0, 0x20)),
                disturbance("INLCR", s -> orInt(s, 0, 0x40)),
                disturbance("IGNCR", s -> orInt(s, 0, 0x80)),
                disturbance("ICRNL", s -> orInt(s, 0, 0x100)),
                disturbance("IXON", s -> orInt(s, 0, 0x400)),
                disturbance("OPOST", s -> orInt(s, 4, 0x1)),
                disturbance("PARENB", s -> orInt(s, 8, 0x100)),
                disturbance("CS7", s -> s.set(JAVA_INT_UNALIGNED, 8,
                        (s.get(JAVA_INT_UNALIGNED, 8) & ~0x30) | 0x20)),
                disturbance("ISIG", s -> orInt(s, 12, 0x1)),
                disturbance("ICANON", s -> orInt(s, 12, 0x2)),
                disturbance("ECHO", s -> orInt(s, 12, 0x8)),
                disturbance("ECHONL", s -> orInt(s, 12, 0x40)),
                disturbance("IEXTEN", s -> orInt(s, 12, 0x8000)),
                disturbance("VMIN=0", s -> s.set(JAVA_BYTE, 17 + 6, (byte) 0)),
                disturbance("VTIME=1", s -> s.set(JAVA_BYTE, 17 + 5, (byte) 1)));
    }

    @NotNull
    private static Arguments disturbance(@NotNull final String name,
                                         @NotNull final Consumer<MemorySegment> change) {
        return Arguments.of(Named.of(name, change));
    }

    private static void orInt(@NotNull final MemorySegment segment, final long offset, final int bits) {
        segment.set(JAVA_INT_UNALIGNED, offset, segment.get(JAVA_INT_UNALIGNED, offset) | bits);
    }

    @ParameterizedTest
    @MethodSource("disturbances")
    void isRawFalseWhenAnyRawBitDisturbed(@NotNull final Consumer<MemorySegment> change) {
        final MemorySegment termios = heapTermios(0x00);
        ABI.makeRaw(termios);
        assertTrue(ABI.isRaw(termios));
        change.accept(termios);
        assertFalse(ABI.isRaw(termios));
    }

    @Test
    void worksOnHeapSegment() {
        final MemorySegment termios = MemorySegment.ofArray(new byte[61]).asSlice(1);
        ABI.makeRaw(termios);
        assertTrue(ABI.isRaw(termios));
        final MemorySegment winsize = MemorySegment.ofArray(new byte[9]).asSlice(1);
        winsize.set(JAVA_SHORT_UNALIGNED, 0, (short) 24);
        winsize.set(JAVA_SHORT_UNALIGNED, 2, (short) 80);
        assertEquals(new TerminalSize(24, 80), ABI.readWinsize(winsize));
    }

    @Test
    void tooSmallSegmentRejected() {
        final MemorySegment small = MemorySegment.ofArray(new byte[59]);
        assertThrows(IllegalArgumentException.class, () -> ABI.makeRaw(small));
        assertThrows(IllegalArgumentException.class, () -> ABI.isRaw(small));
        final MemorySegment seven = MemorySegment.ofArray(new byte[7]);
        assertThrows(IllegalArgumentException.class, () -> ABI.readWinsize(seven));
        assertThrows(IllegalArgumentException.class, () -> ABI.setPollFd(seven, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> ABI.readRevents(seven));
        assertArrayEquals(new byte[59], small.toArray(JAVA_BYTE));
    }

    @Test
    void nullSegmentRejected() {
        assertThrows(NullPointerException.class, () -> ABI.makeRaw(null));
        assertThrows(NullPointerException.class, () -> ABI.isRaw(null));
        assertThrows(NullPointerException.class, () -> ABI.readWinsize(null));
        assertThrows(NullPointerException.class, () -> ABI.setPollFd(null, 0, 1));
        assertThrows(NullPointerException.class, () -> ABI.readRevents(null));
    }

    @Test
    void readWinsizeMasksUnsigned() {
        final MemorySegment winsize = MemorySegment.ofArray(
                new byte[] {(byte) 0xFF, (byte) 0xFF, 0x00, (byte) 0x80, 0, 0, 0, 0});
        assertEquals(new TerminalSize(65535, 32768), ABI.readWinsize(winsize));
    }

    @Test
    void setPollFdAndReadReventsRoundTrip() {
        final byte[] bytes = new byte[8];
        Arrays.fill(bytes, (byte) 0xEE);
        final MemorySegment pollfd = MemorySegment.ofArray(bytes);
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
        assertThrows(IllegalArgumentException.class, () -> ABI.setPollFd(pollfd, 0, -1));
        assertThrows(IllegalArgumentException.class, () -> ABI.setPollFd(pollfd, 0, 0x10000));
        ABI.setPollFd(pollfd, 0, 0xFFFF);
        assertArrayEquals(new byte[] {0, 0, 0, 0, (byte) 0xFF, (byte) 0xFF, 0, 0}, pollfd.toArray(JAVA_BYTE));
    }

    @Test
    void makeRawIsByteIdenticalToGlibcCfmakeraw() {
        assumeTrue(PseudoTerminal.supported());
        final byte[] indexPattern = new byte[60];
        for (int i = 0; i < indexPattern.length; i++) {
            indexPattern[i] = (byte) i;
        }
        final byte[][] patterns = {new byte[60], filled(0xFF), filled(0xA5), indexPattern};
        for (final byte[] pattern : patterns) {
            try (Arena arena = Arena.ofConfined()) {
                final MemorySegment glibc = arena.allocate(ABI.termiosLayout());
                MemorySegment.copy(pattern, 0, glibc, JAVA_BYTE, 0, 60);
                PseudoTerminal.cfmakeraw(glibc);

                final MemorySegment ours = MemorySegment.ofArray(pattern.clone());
                ABI.makeRaw(ours);

                assertArrayEquals(glibc.toArray(JAVA_BYTE), ours.toArray(JAVA_BYTE),
                        "pattern starting " + Arrays.toString(Arrays.copyOf(pattern, 4)));
            }
        }
    }

    @NotNull
    private static byte[] filled(final int value) {
        final byte[] bytes = new byte[60];
        Arrays.fill(bytes, (byte) value);
        return bytes;
    }
}

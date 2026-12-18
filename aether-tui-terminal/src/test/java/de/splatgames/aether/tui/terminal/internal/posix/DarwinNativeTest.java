package de.splatgames.aether.tui.terminal.internal.posix;

import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;

import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_LONG_UNALIGNED;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Checks {@link DarwinTermios} against the running macOS C library and kernel: the C type widths,
 * the speed offsets through {@code cfgetispeed}/{@code cfsetispeed}, byte identity with the real
 * {@code cfmakeraw}, the defaults a fresh pty reports at the derived offsets, a raw-mode
 * round trip, {@code TIOCGWINSZ}, {@code isatty} on a pipe and {@code poll} with a four-byte
 * {@code nfds_t}. Skipped on every other platform.
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
@EnabledOnOs(value = OS.MAC, architectures = {"aarch64", "x86_64"})
class DarwinNativeTest {

    @NotNull
    private static final DarwinTermios ABI = DarwinTermios.INSTANCE;

    private static final int PENDIN_BYTE = 27;

    private static final int PENDIN_BIT = 0x20;

    @NotNull
    private static byte[] withoutPendin(@NotNull final byte[] termios) {
        final byte[] copy = termios.clone();
        copy[PENDIN_BYTE] = (byte) (copy[PENDIN_BYTE] & ~PENDIN_BIT);
        return copy;
    }

    @NotNull
    private static MemorySegment nativeCopy(@NotNull final Arena arena, @NotNull final byte[] bytes) {
        final MemorySegment segment = arena.allocate(bytes.length, 8);
        MemorySegment.copy(bytes, 0, segment, JAVA_BYTE, 0, bytes.length);
        return segment;
    }

    @Test
    void cLongAndSizeTAreEightBytes() {
        assertEquals(8, Linker.nativeLinker().canonicalLayouts().get("long").byteSize());
        assertEquals(8, Linker.nativeLinker().canonicalLayouts().get("size_t").byteSize());
    }

    @Test
    void libcSymbolsResolve() {
        final SymbolLookup lookup = Linker.nativeLinker().defaultLookup();
        for (final String symbol : new String[] {"isatty", "tcgetattr", "tcsetattr", "ioctl", "poll", "read",
                "write", "openpty", "cfmakeraw", "cfgetispeed"}) {
            assertTrue(lookup.find(symbol).isPresent(), symbol);
        }
        new LibC(ABI);
    }

    @Test
    void speedOffsetsMatchLibc() {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment termios = arena.allocate(80, 8);
            termios.fill((byte) 0xA5);
            termios.set(JAVA_LONG_UNALIGNED, 56, 0x0102030405060708L);
            termios.set(JAVA_LONG_UNALIGNED, 64, 0x1112131415161718L);
            assertEquals(0x0102030405060708L, DarwinPseudoTerminal.cfgetispeed(termios));
            assertEquals(0x1112131415161718L, DarwinPseudoTerminal.cfgetospeed(termios));

            final byte[] before = termios.toArray(JAVA_BYTE);
            assertEquals(0, DarwinPseudoTerminal.cfsetispeed(termios, 38400));
            final byte[] afterInput = before.clone();
            System.arraycopy(new byte[] {0x00, (byte) 0x96, 0, 0, 0, 0, 0, 0}, 0, afterInput, 56, 8);
            assertArrayEquals(afterInput, termios.toArray(JAVA_BYTE));

            assertEquals(0, DarwinPseudoTerminal.cfsetospeed(termios, 19200));
            final byte[] afterOutput = afterInput.clone();
            System.arraycopy(new byte[] {0x00, 0x4B, 0, 0, 0, 0, 0, 0}, 0, afterOutput, 64, 8);
            assertArrayEquals(afterOutput, termios.toArray(JAVA_BYTE));

            for (int i = 72; i < 80; i++) {
                assertEquals((byte) 0xA5, termios.get(JAVA_BYTE, i), "byte " + i);
            }
        }
    }

    @Test
    void makeRawIsByteIdenticalToDarwinCfmakeraw() {
        final byte[][] patterns = {new byte[72], DarwinTermiosTest.filled(72, 0xFF),
                DarwinTermiosTest.filled(72, 0xA5), DarwinTermiosTest.indexPattern(72)};
        final byte[][] results = new byte[patterns.length][];
        for (int p = 0; p < patterns.length; p++) {
            try (Arena arena = Arena.ofConfined()) {
                final MemorySegment darwin = nativeCopy(arena, patterns[p]);
                DarwinPseudoTerminal.cfmakeraw(darwin);

                final MemorySegment ours = MemorySegment.ofArray(patterns[p].clone());
                ABI.makeRaw(ours);

                results[p] = darwin.toArray(JAVA_BYTE);
                assertArrayEquals(results[p], ours.toArray(JAVA_BYTE),
                        "pattern starting " + Arrays.toString(Arrays.copyOf(patterns[p], 4)));
            }
        }
        assertArrayEquals(DarwinTermiosTest.cfmakerawZeros(), results[0]);
        assertArrayEquals(DarwinTermiosTest.cfmakerawOnes(), results[1]);
        assertArrayEquals(DarwinTermiosTest.cfmakerawIndex(), results[3]);
    }

    @Test
    void tcgetattrWritesExactlyTheStructAndDefaultsSitAtDerivedOffsets() throws IOException {
        final LibC libc = new LibC(ABI);
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80); Arena arena = Arena.ofConfined()) {
            final MemorySegment state = libc.allocateCallState(arena);
            final MemorySegment termios = arena.allocate(80, 8);
            termios.fill((byte) 0xA5);
            assertEquals(0, libc.tcgetattr(state, pty.slaveFd(), termios));
            for (int i = 72; i < 80; i++) {
                assertEquals((byte) 0xA5, termios.get(JAVA_BYTE, i), "byte " + i);
            }
            assertEquals(9600L, termios.get(JAVA_LONG_UNALIGNED, 56));
            assertEquals(9600L, termios.get(JAVA_LONG_UNALIGNED, 64));
            assertEquals(4, termios.get(JAVA_BYTE, 32));
            assertEquals(3, termios.get(JAVA_BYTE, 40));
            assertEquals(1, termios.get(JAVA_BYTE, 48));
            assertEquals(0, termios.get(JAVA_BYTE, 49));
            assertEquals(0x300L, termios.get(JAVA_LONG_UNALIGNED, 16) & 0x300L);
            assertEquals(0x108L, termios.get(JAVA_LONG_UNALIGNED, 24) & 0x108L);
            assertNotEquals(0L, termios.get(JAVA_LONG_UNALIGNED, 0) & 0x100L);
            assertNotEquals(0L, termios.get(JAVA_LONG_UNALIGNED, 8) & 0x1L);
        }
    }

    @Test
    void tcsetattrRoundTripOfRawSettings() throws IOException {
        final LibC libc = new LibC(ABI);
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80); Arena arena = Arena.ofConfined()) {
            final MemorySegment state = libc.allocateCallState(arena);
            final MemorySegment termios = arena.allocate(ABI.termiosLayout());
            assertEquals(0, libc.tcgetattr(state, pty.slaveFd(), termios));
            final byte[] original = termios.toArray(JAVA_BYTE);

            ABI.makeRaw(termios);
            final byte[] written = termios.toArray(JAVA_BYTE);
            assertEquals(0, libc.tcsetattr(state, pty.slaveFd(), ABI.tcsaNow(), termios));

            final MemorySegment readback = arena.allocate(ABI.termiosLayout());
            assertEquals(0, libc.tcgetattr(state, pty.slaveFd(), readback));
            assertTrue(ABI.isRaw(readback));
            assertArrayEquals(withoutPendin(written), withoutPendin(readback.toArray(JAVA_BYTE)));

            MemorySegment.copy(original, 0, termios, JAVA_BYTE, 0, original.length);
            assertEquals(0, libc.tcsetattr(state, pty.slaveFd(), ABI.tcsaNow(), termios));
            assertEquals(0, libc.tcgetattr(state, pty.slaveFd(), readback));
            assertArrayEquals(withoutPendin(original), withoutPendin(readback.toArray(JAVA_BYTE)));
        }
    }

    @Test
    void ioctlTiocgwinszReadsOpenptyWinsize() throws IOException {
        final LibC libc = new LibC(ABI);
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(33, 101); Arena arena = Arena.ofConfined()) {
            final MemorySegment state = libc.allocateCallState(arena);
            final MemorySegment winsize = arena.allocate(ABI.winsizeLayout());
            assertEquals(0, libc.ioctl(state, pty.slaveFd(), ABI.tiocgwinsz(), winsize));
            assertEquals(new TerminalSize(33, 101), ABI.readWinsize(winsize));
        }
    }

    @Test
    void isattyOnPipeReturnsZeroWithEnotty() throws IOException {
        final LibC libc = new LibC(ABI);
        final int[] pipe = DarwinPseudoTerminal.pipe();
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment state = libc.allocateCallState(arena);
            final MemorySegment termios = arena.allocate(ABI.termiosLayout());
            for (final int fd : pipe) {
                assertEquals(0, libc.isatty(state, fd));
                assertEquals(25, LibC.errno(state));
                assertEquals(-1, libc.tcgetattr(state, fd, termios));
                assertEquals(25, LibC.errno(state));
            }
        } finally {
            DarwinPseudoTerminal.closeFd(pipe[0]);
            DarwinPseudoTerminal.closeFd(pipe[1]);
        }
    }

    @Test
    void pollWithIntNfdsTimesOutAndThenReportsInput() throws IOException {
        final LibC libc = new LibC(ABI);
        // Shared, not confined: assertTimeoutPreemptively runs the second poll on another thread.
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80); Arena arena = Arena.ofShared()) {
            final MemorySegment state = libc.allocateCallState(arena);
            final MemorySegment pollfd = arena.allocate(ABI.pollfdLayout());
            ABI.setPollFd(pollfd, pty.slaveFd(), ABI.pollIn());
            assertEquals(0, libc.poll(state, pollfd, 1, 0));

            pty.writeToMaster("a\n".getBytes(StandardCharsets.US_ASCII));
            final int ready = assertTimeoutPreemptively(Duration.ofMinutes(2),
                    () -> libc.poll(state, pollfd, 1, 60_000));
            assertEquals(1, ready);
            assertNotEquals(0, ABI.readRevents(pollfd) & ABI.pollIn());
        }
    }
}

package de.splatgames.aether.tui.terminal.internal.posix;

import de.splatgames.aether.tui.terminal.ColorDepth;
import de.splatgames.aether.tui.terminal.RawByteChannel;
import de.splatgames.aether.tui.terminal.RawModeHandle;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;

import static java.lang.foreign.ValueLayout.JAVA_LONG_UNALIGNED;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Runs {@link PosixTerminalProvider}, {@link PosixRawModeHandle} and {@link PosixRawByteChannel}
 * with {@link DarwinTermios} against a real Darwin pseudo terminal: opening, window size, the raw
 * mode Darwin {@code cfmakeraw} defines and its restore, idempotent closing, the effect of raw mode
 * on input and output, hang-up, and the macOS branch of {@link Terminal#open()}. Skipped on every
 * other platform.
 *
 * <p>Restored settings are compared with the {@code PENDIN} bit masked out, because the Darwin
 * kernel merges its own {@code PENDIN} state into the local flags it stores.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
@EnabledOnOs(value = OS.MAC, architectures = {"aarch64", "x86_64"})
class DarwinTerminalProviderTest {

    @NotNull
    private static final Duration GUARD = Duration.ofMinutes(2);

    @NotNull
    private static final Duration WAIT = Duration.ofSeconds(60);

    @NotNull
    private static PosixTerminalProvider openTerminal(@NotNull final DarwinPseudoTerminal pty)
            throws IOException {
        return PosixTerminalProvider.open(DarwinTermios.INSTANCE, pty.slaveFd(), pty.slaveFd(), Map.of());
    }

    @Contract(pure = true)
    private static long longAt(@NotNull final byte[] termios, final int offset) {
        return MemorySegment.ofArray(termios).get(JAVA_LONG_UNALIGNED, offset);
    }

    @Contract(value = "_ -> new", pure = true)
    @NotNull
    private static byte[] withoutPendin(@NotNull final byte[] termios) {
        final byte[] copy = termios.clone();
        copy[27] = (byte) (copy[27] & ~0x20);
        return copy;
    }

    private static void assertSameExceptPendin(@NotNull final byte[] expected, @NotNull final byte[] actual) {
        assertArrayEquals(withoutPendin(expected), withoutPendin(actual));
    }

    @NotNull
    private static byte[] readExactly(@NotNull final RawByteChannel channel, final int count) {
        return assertTimeoutPreemptively(GUARD, () -> {
            final byte[] result = new byte[count];
            int filled = 0;
            while (filled < count) {
                final int n = channel.read(result, filled, count - filled, WAIT);
                if (n < 0) {
                    throw new AssertionError("end of input after " + filled + " bytes");
                }
                filled += n;
            }
            return result;
        });
    }

    @Test
    void openOnPtySucceedsWithoutChangingState() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80)) {
            final byte[] before = pty.slaveTermios();
            try (PosixTerminalProvider terminal = openTerminal(pty)) {
                assertNotNull(terminal.channel());
                assertSame(terminal.channel(), terminal.channel());
                assertEquals(ColorDepth.BASIC_16, terminal.capabilities().colorDepth());
                assertArrayEquals(before, pty.slaveTermios());
            }
            assertArrayEquals(before, pty.slaveTermios());
        }
    }

    @Test
    void openRejectsPipeInputAndOutput() throws IOException {
        final int[] pipe = DarwinPseudoTerminal.pipe();
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80)) {
            final int readEnd = pipe[0];
            final int writeEnd = pipe[1];
            assertEquals("file descriptor " + readEnd + " is not a terminal (errno 25)",
                    assertThrows(IOException.class, () -> PosixTerminalProvider.open(DarwinTermios.INSTANCE,
                            readEnd, pty.slaveFd(), Map.of())).getMessage());
            assertEquals("file descriptor " + writeEnd + " is not a terminal (errno 25)",
                    assertThrows(IOException.class, () -> PosixTerminalProvider.open(DarwinTermios.INSTANCE,
                            pty.slaveFd(), writeEnd, Map.of())).getMessage());
        } finally {
            DarwinPseudoTerminal.closeFd(pipe[0]);
            DarwinPseudoTerminal.closeFd(pipe[1]);
        }
    }

    @Test
    void sizeReportsOpenptyWinsize() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(33, 101);
             PosixTerminalProvider terminal = openTerminal(pty)) {
            assertEquals(new TerminalSize(33, 101), terminal.size());
        }
    }

    @Test
    void sizeFollowsResize() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(33, 101);
             PosixTerminalProvider terminal = openTerminal(pty)) {
            pty.resize(50, 200);
            assertEquals(new TerminalSize(50, 200), terminal.size());
        }
    }

    @Test
    void sizeMasksLargeRows() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80);
             PosixTerminalProvider terminal = openTerminal(pty)) {
            pty.resize(65535, 1);
            assertEquals(new TerminalSize(65535, 1), terminal.size());
        }
    }

    @Test
    void sizeAfterCloseThrowsIse() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80);
             PosixTerminalProvider terminal = openTerminal(pty)) {
            terminal.close();
            assertEquals("terminal is closed",
                    assertThrows(IllegalStateException.class, terminal::size).getMessage());
        }
    }

    @Test
    void enterRawModeAppliesDarwinCfmakerawFlags() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80);
             PosixTerminalProvider terminal = openTerminal(pty)) {
            final byte[] before = pty.slaveTermios();
            try (RawModeHandle raw = terminal.enterRawMode()) {
                final byte[] after = pty.slaveTermios();
                assertEquals((longAt(before, 0) & ~0x27FEL) | 0x1L, longAt(after, 0));
                assertEquals(longAt(before, 8) & ~0x1L, longAt(after, 8));
                assertEquals((longAt(before, 16) & ~0x1300L) | 0xB00L, longAt(after, 16));
                assertEquals(longAt(before, 24) & 0x5FBFFA61L & 0xFFFFFFFFL & ~0x20000000L,
                        longAt(after, 24) & 0xFFFFFFFFL & ~0x20000000L);
                assertEquals(1, after[48]);
                assertEquals(0, after[49]);
                assertTrue(DarwinTermios.INSTANCE.isRaw(MemorySegment.ofArray(after)));
            }
        }
    }

    @Test
    void closeRestoresOriginalTermiosExceptPendin() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80);
             PosixTerminalProvider terminal = openTerminal(pty)) {
            final byte[] before = pty.slaveTermios();
            final RawModeHandle raw = terminal.enterRawMode();
            assertFalse(Arrays.equals(before, pty.slaveTermios()));
            raw.close();
            assertSameExceptPendin(before, pty.slaveTermios());
        }
    }

    @Test
    void terminalCloseRestoresActiveRawMode() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80)) {
            final byte[] before = pty.slaveTermios();
            final PosixTerminalProvider terminal = openTerminal(pty);
            final PosixRawModeHandle raw = (PosixRawModeHandle) terminal.enterRawMode();
            terminal.close();
            assertTrue(raw.isClosed());
            assertSameExceptPendin(before, pty.slaveTermios());
            assertFalse(Runtime.getRuntime().removeShutdownHook(raw.shutdownHook()));
        }
    }

    @Test
    void enterRawModeTwiceThrowsIse() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80);
             PosixTerminalProvider terminal = openTerminal(pty)) {
            final byte[] before = pty.slaveTermios();
            try (RawModeHandle raw = terminal.enterRawMode()) {
                final byte[] rawTermios = pty.slaveTermios();
                assertEquals("raw mode is already active",
                        assertThrows(IllegalStateException.class, terminal::enterRawMode).getMessage());
                assertArrayEquals(rawTermios, pty.slaveTermios());
            }
            assertSameExceptPendin(before, pty.slaveTermios());
        }
    }

    @Test
    void closeTwiceIsNoOp() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80)) {
            final byte[] before = pty.slaveTermios();
            final PosixTerminalProvider terminal = openTerminal(pty);
            terminal.enterRawMode();
            terminal.close();
            terminal.close();
            assertSameExceptPendin(before, pty.slaveTermios());
        }
    }

    @Test
    void handleCloseTwiceIsNoOp() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80);
             PosixTerminalProvider terminal = openTerminal(pty)) {
            final byte[] before = pty.slaveTermios();
            final RawModeHandle raw = terminal.enterRawMode();
            raw.close();
            assertSameExceptPendin(before, pty.slaveTermios());
            final RawModeHandle second = terminal.enterRawMode();
            raw.close();
            assertTrue(DarwinTermios.INSTANCE.isRaw(MemorySegment.ofArray(pty.slaveTermios())));
            second.close();
            assertSameExceptPendin(before, pty.slaveTermios());
        }
    }

    @Test
    void controlBytesArriveUntranslatedInRawMode() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80);
             PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            final byte[] typed = {0x03, 0x1A, 0x1C, 0x0D, 0x7F};
            pty.writeToMaster(typed);
            assertArrayEquals(new byte[] {0x03, 0x1A, 0x1C, 0x0D, 0x7F}, readExactly(terminal.channel(), 5));
        }
    }

    @Test
    void noEchoInRawMode() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80);
             PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            pty.writeToMaster(new byte[] {'x'});
            assertEquals(0, pty.readFromMaster(16, Duration.ofMillis(200)).length);
        }
    }

    @Test
    void outputIsNotPostProcessedInRawMode() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80);
             PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            final byte[] output = "a\nb".getBytes(StandardCharsets.US_ASCII);
            terminal.channel().write(output, 0, output.length);
            final byte[] received = assertTimeoutPreemptively(GUARD, () -> {
                byte[] all = new byte[0];
                while (all.length < 3) {
                    final byte[] chunk = pty.readFromMaster(16, WAIT);
                    if (chunk.length == 0) {
                        break;
                    }
                    final byte[] joined = Arrays.copyOf(all, all.length + chunk.length);
                    System.arraycopy(chunk, 0, joined, all.length, chunk.length);
                    all = joined;
                }
                return all;
            });
            assertArrayEquals(new byte[] {0x61, 0x0A, 0x62}, received);
        }
    }

    @Test
    void zeroTimeoutReadWithoutInputReturnsZero() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80);
             PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            assertEquals(0, terminal.channel().read(new byte[8], 0, 8, Duration.ZERO));
        }
    }

    @Test
    void readAfterHangupDoesNotBlockOrReturnData() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80);
             PosixTerminalProvider terminal = openTerminal(pty)) {
            pty.closeMaster();
            assertTimeoutPreemptively(GUARD, () -> {
                final byte[] buffer = new byte[16];
                for (int attempt = 0; attempt < 3; attempt++) {
                    final int n;
                    try {
                        n = terminal.channel().read(buffer, 0, buffer.length, WAIT);
                    } catch (IOException expected) {
                        return;
                    }
                    assertFalse(n > 0, "read returned data after hang-up: " + n);
                    if (n == -1) {
                        return;
                    }
                }
                fail("read returned 0 three times after hang-up instead of end of input or an IOException");
            });
        }
    }

    @Test
    void writeAfterHangupThrowsIOException() throws IOException {
        try (DarwinPseudoTerminal pty = DarwinPseudoTerminal.open(24, 80);
             PosixTerminalProvider terminal = openTerminal(pty)) {
            pty.closeMaster();
            final byte[] output = {'a'};
            assertTimeoutPreemptively(GUARD,
                    () -> assertThrows(IOException.class, () -> terminal.channel().write(output, 0, 1)));
        }
    }

    @Test
    void terminalOpenFailsWhenStdinIsNotATerminal() {
        final LibC libc = new LibC(DarwinTermios.INSTANCE);
        try (Arena arena = Arena.ofConfined()) {
            assumeTrue(libc.isatty(libc.allocateCallState(arena), 0) != 1);
        }
        assertEquals("file descriptor 0 is not a terminal (errno 25)",
                assertThrows(IOException.class, Terminal::open).getMessage());
    }
}

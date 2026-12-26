package de.splatgames.aether.tui.terminal.internal.posix;

import de.splatgames.aether.tui.terminal.ColorDepth;
import de.splatgames.aether.tui.terminal.RawByteChannel;
import de.splatgames.aether.tui.terminal.RawModeHandle;
import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.foreign.MemorySegment;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;

import static java.lang.foreign.ValueLayout.JAVA_INT_UNALIGNED;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Tests of {@link PosixTerminalProvider} and {@link PosixRawModeHandle}: opening and its argument
 * checks, capabilities, window size, entering and restoring raw mode, idempotent closing, restore
 * failures after a hang-up, the shutdown hook, the effect of raw mode on input, and concurrent
 * closing without deadlock.
 *
 * <p>Every test that needs a terminal runs against a {@link PseudoTerminal} and skips itself where
 * the pseudo terminal helpers are not supported.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
class PosixTerminalProviderTest {

    @NotNull
    private static final Duration GUARD = Duration.ofMinutes(2);

    @NotNull
    private static final Duration WAIT = Duration.ofSeconds(60);

    @NotNull
    private static PseudoTerminal openPty(final int rows, final int columns) throws IOException {
        assumeTrue(PseudoTerminal.supported());
        return PseudoTerminal.open(rows, columns);
    }

    @NotNull
    private static PseudoTerminal openPty() throws IOException {
        return openPty(24, 80);
    }

    @NotNull
    private static PosixTerminalProvider openTerminal(@NotNull final PseudoTerminal pty) throws IOException {
        return PosixTerminalProvider.open(LinuxTermios.INSTANCE, pty.slaveFd(), pty.slaveFd(), Map.of());
    }

    @Contract(pure = true)
    private static int intAt(@NotNull final byte[] termios, final int offset) {
        return MemorySegment.ofArray(termios).get(JAVA_INT_UNALIGNED, offset);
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
    void openOnPtySucceeds() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            assertNotNull(terminal.channel());
            assertSame(terminal.channel(), terminal.channel());
            assertEquals(ColorDepth.BASIC_16, terminal.capabilities().colorDepth());
        }
    }

    @Test
    void openDoesNotChangeTerminalState() throws IOException {
        try (PseudoTerminal pty = openPty()) {
            final byte[] before = pty.slaveTermios();
            try (PosixTerminalProvider terminal = openTerminal(pty)) {
                assertArrayEquals(before, pty.slaveTermios());
            }
            assertArrayEquals(before, pty.slaveTermios());
        }
    }

    @Test
    void openRejectsNonTerminalInput() throws IOException {
        try (PseudoTerminal pty = openPty()) {
            final int devNull = PseudoTerminal.openDevNull();
            try {
                final IOException e = assertThrows(IOException.class,
                        () -> PosixTerminalProvider.open(LinuxTermios.INSTANCE, devNull, pty.slaveFd(), Map.of()));
                assertEquals("file descriptor " + devNull + " is not a terminal (errno 25)", e.getMessage());
            } finally {
                PseudoTerminal.closeFd(devNull);
            }
        }
    }

    @Test
    void openRejectsNonTerminalOutput() throws IOException {
        try (PseudoTerminal pty = openPty()) {
            final int devNull = PseudoTerminal.openDevNull();
            try {
                final IOException e = assertThrows(IOException.class,
                        () -> PosixTerminalProvider.open(LinuxTermios.INSTANCE, pty.slaveFd(), devNull, Map.of()));
                assertEquals("file descriptor " + devNull + " is not a terminal (errno 25)", e.getMessage());
            } finally {
                PseudoTerminal.closeFd(devNull);
            }
        }
    }

    @Test
    void openRejectsNegativeFd() {
        assertEquals("inputFd must not be negative: -1", assertThrows(IllegalArgumentException.class,
                () -> PosixTerminalProvider.open(LinuxTermios.INSTANCE, -1, 1, Map.of())).getMessage());
        assertEquals("outputFd must not be negative: -2", assertThrows(IllegalArgumentException.class,
                () -> PosixTerminalProvider.open(LinuxTermios.INSTANCE, 0, -2, Map.of())).getMessage());
    }

    @Test
    void openRejectsNulls() {
        assertEquals("abi", assertThrows(NullPointerException.class,
                () -> PosixTerminalProvider.open(null, 0, 1, Map.of())).getMessage());
        assertEquals("environment", assertThrows(NullPointerException.class,
                () -> PosixTerminalProvider.open(LinuxTermios.INSTANCE, 0, 1, null)).getMessage());
    }

    @Test
    void capabilitiesComeFromGivenEnvironment() throws IOException {
        try (PseudoTerminal pty = openPty();
             PosixTerminalProvider terminal = PosixTerminalProvider.open(LinuxTermios.INSTANCE,
                     pty.slaveFd(), pty.slaveFd(), Map.of("COLORTERM", "truecolor"))) {
            assertEquals(ColorDepth.TRUE_COLOR, terminal.capabilities().colorDepth());
            terminal.close();
            assertEquals(ColorDepth.TRUE_COLOR, terminal.capabilities().colorDepth());
        }
    }

    @Test
    void sizeReportsOpenptyWinsize() throws IOException {
        try (PseudoTerminal pty = openPty(40, 120); PosixTerminalProvider terminal = openTerminal(pty)) {
            assertEquals(new TerminalSize(40, 120), terminal.size());
        }
    }

    @Test
    void sizeFollowsResize() throws IOException {
        try (PseudoTerminal pty = openPty(40, 120); PosixTerminalProvider terminal = openTerminal(pty)) {
            pty.resize(50, 132);
            assertEquals(new TerminalSize(50, 132), terminal.size());
            pty.resize(1, 2);
            assertEquals(new TerminalSize(1, 2), terminal.size());
        }
    }

    @Test
    void sizeMasksLargeRows() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            pty.resize(65535, 32768);
            assertEquals(new TerminalSize(65535, 32768), terminal.size());
        }
    }

    @Test
    void sizeOfUnsizedPtyIsZero() throws IOException {
        try (PseudoTerminal pty = openPty(0, 0); PosixTerminalProvider terminal = openTerminal(pty)) {
            final TerminalSize size = terminal.size();
            assertEquals(new TerminalSize(0, 0), size);
            assertTrue(size.isEmpty());
        }
    }

    @Test
    void sizeAfterCloseThrowsIse() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            terminal.close();
            assertEquals("terminal is closed",
                    assertThrows(IllegalStateException.class, terminal::size).getMessage());
        }
    }

    @Test
    void sizeAfterHangupThrowsIOException() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            pty.closeMaster();
            final IOException e = assertThrows(IOException.class, terminal::size);
            assertEquals("ioctl(TIOCGWINSZ) failed on file descriptor " + pty.slaveFd() + " (errno 5)",
                    e.getMessage());
        }
    }

    @Test
    void enterRawModeAppliesCfmakerawFlags() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final byte[] before = pty.slaveTermios();
            try (RawModeHandle raw = terminal.enterRawMode()) {
                final byte[] after = pty.slaveTermios();
                assertEquals(intAt(before, 0) & ~0x5EB, intAt(after, 0));
                assertEquals(intAt(before, 4) & ~0x1, intAt(after, 4));
                assertEquals((intAt(before, 8) & ~0x130) | 0x30, intAt(after, 8));
                assertEquals(intAt(before, 12) & ~0x804B, intAt(after, 12));
                assertEquals(1, after[17 + 6]);
                assertEquals(0, after[17 + 5]);
                assertTrue(LinuxTermios.INSTANCE.isRaw(MemorySegment.ofArray(after)));
            }
        }
    }

    @Test
    void closeRestoresOriginalTermiosBytes() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final byte[] before = pty.slaveTermios();
            final RawModeHandle raw = terminal.enterRawMode();
            assertFalse(Arrays.equals(before, pty.slaveTermios()));
            raw.close();
            assertArrayEquals(before, pty.slaveTermios());
        }
    }

    @Test
    void enterRawModeTwiceThrowsIse() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final byte[] before = pty.slaveTermios();
            try (RawModeHandle raw = terminal.enterRawMode()) {
                final byte[] rawTermios = pty.slaveTermios();
                assertEquals("raw mode is already active",
                        assertThrows(IllegalStateException.class, terminal::enterRawMode).getMessage());
                assertArrayEquals(rawTermios, pty.slaveTermios());
            }
            assertArrayEquals(before, pty.slaveTermios());
        }
    }

    @Test
    void enterRawModeAgainAfterHandleClose() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final byte[] before = pty.slaveTermios();
            terminal.enterRawMode().close();
            try (RawModeHandle second = terminal.enterRawMode()) {
                assertTrue(LinuxTermios.INSTANCE.isRaw(MemorySegment.ofArray(pty.slaveTermios())));
            }
            assertArrayEquals(before, pty.slaveTermios());
        }
    }

    @Test
    void enterRawModeAfterCloseThrowsIse() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final byte[] before = pty.slaveTermios();
            terminal.close();
            assertEquals("terminal is closed",
                    assertThrows(IllegalStateException.class, terminal::enterRawMode).getMessage());
            assertArrayEquals(before, pty.slaveTermios());
        }
    }

    @Test
    void terminalCloseRestoresActiveRawMode() throws IOException {
        try (PseudoTerminal pty = openPty()) {
            final byte[] before = pty.slaveTermios();
            final PosixTerminalProvider terminal = openTerminal(pty);
            final PosixRawModeHandle raw = (PosixRawModeHandle) terminal.enterRawMode();
            terminal.close();
            assertTrue(raw.isClosed());
            assertArrayEquals(before, pty.slaveTermios());
            assertFalse(Runtime.getRuntime().removeShutdownHook(raw.shutdownHook()));
        }
    }

    @Test
    void terminalCloseRunsTheActionWhileTheChannelStillAcceptsWrites() throws IOException {
        try (PseudoTerminal pty = openPty()) {
            final byte[] before = pty.slaveTermios();
            final PosixTerminalProvider terminal = openTerminal(pty);
            final PosixRawModeHandle raw = (PosixRawModeHandle) terminal.enterRawMode();
            final List<String> seen = new CopyOnWriteArrayList<>();
            raw.beforeTerminalClose(() -> {
                seen.add("raw closed: " + raw.isClosed());
                try {
                    final byte[] bye = {'b', 'y', 'e'};
                    terminal.channel().write(bye, 0, bye.length);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            });
            terminal.close();
            assertEquals(List.of("raw closed: false"), seen);
            assertArrayEquals(new byte[] {'b', 'y', 'e'}, pty.readFromMaster(16, WAIT));
            assertTrue(raw.isClosed());
            assertArrayEquals(before, pty.slaveTermios());
            assertThrows(java.nio.channels.ClosedChannelException.class,
                    () -> terminal.channel().write(new byte[1], 0, 1));
            terminal.close();
            assertEquals(1, seen.size());
        }
    }

    @Test
    void laterActionReplacesTheEarlierOne() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final RawModeHandle raw = terminal.enterRawMode();
            final List<String> runs = new ArrayList<>();
            raw.beforeTerminalClose(() -> runs.add("first"));
            raw.beforeTerminalClose(() -> runs.add("second"));
            terminal.close();
            assertEquals(List.of("second"), runs);
        }
    }

    @Test
    void handleCloseDoesNotRunTheActionAndTerminalCloseLaterNeither() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final RawModeHandle raw = terminal.enterRawMode();
            final List<String> runs = new ArrayList<>();
            raw.beforeTerminalClose(() -> runs.add("ran"));
            raw.close();
            raw.beforeTerminalClose(() -> runs.add("after close"));
            terminal.close();
            assertEquals(List.of(), runs);
        }
    }

    @Test
    void actionRejectsNull() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            assertEquals("action", assertThrows(NullPointerException.class,
                    () -> raw.beforeTerminalClose(null)).getMessage());
        }
    }

    @Test
    void failingActionIsThrownAfterTheTerminalIsClosed() throws IOException {
        try (PseudoTerminal pty = openPty()) {
            final byte[] before = pty.slaveTermios();
            final PosixTerminalProvider terminal = openTerminal(pty);
            final PosixRawModeHandle raw = (PosixRawModeHandle) terminal.enterRawMode();
            final IllegalStateException failure = new IllegalStateException("action failed");
            raw.beforeTerminalClose(() -> {
                throw failure;
            });
            assertSame(failure, assertThrows(IllegalStateException.class, terminal::close));
            assertTrue(raw.isClosed());
            assertArrayEquals(before, pty.slaveTermios());
            assertEquals(-1, terminal.channel().read(new byte[1], 0, 1, Duration.ZERO));
            terminal.close();
        }
    }

    @Test
    void failingActionCarriesARestoreFailureAsSuppressed() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final RawModeHandle raw = terminal.enterRawMode();
            final IllegalStateException failure = new IllegalStateException("action failed");
            raw.beforeTerminalClose(() -> {
                throw failure;
            });
            pty.closeMaster();
            assertSame(failure, assertThrows(IllegalStateException.class, terminal::close));
            assertEquals(1, failure.getSuppressed().length);
            assertInstanceOf(UncheckedIOException.class, failure.getSuppressed()[0]);
            assertThrows(IllegalStateException.class, terminal::size);
        }
    }

    @Test
    void actionThatClosesTheTerminalItselfClosesItOnce() throws IOException {
        try (PseudoTerminal pty = openPty()) {
            final byte[] before = pty.slaveTermios();
            final PosixTerminalProvider terminal = openTerminal(pty);
            final PosixRawModeHandle raw = (PosixRawModeHandle) terminal.enterRawMode();
            final List<String> runs = new ArrayList<>();
            raw.beforeTerminalClose(() -> {
                runs.add("ran");
                terminal.close();
            });
            terminal.close();
            assertEquals(List.of("ran"), runs);
            assertTrue(raw.isClosed());
            assertArrayEquals(before, pty.slaveTermios());
        }
    }

    @Test
    void closeTwiceIsNoOp() throws IOException {
        try (PseudoTerminal pty = openPty()) {
            final byte[] before = pty.slaveTermios();
            final PosixTerminalProvider terminal = openTerminal(pty);
            terminal.enterRawMode();
            terminal.close();
            terminal.close();
            assertArrayEquals(before, pty.slaveTermios());
        }
    }

    @Test
    void handleCloseTwiceIsNoOp() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final byte[] before = pty.slaveTermios();
            final RawModeHandle raw = terminal.enterRawMode();
            raw.close();
            assertArrayEquals(before, pty.slaveTermios());
            final RawModeHandle second = terminal.enterRawMode();
            raw.close();
            assertTrue(LinuxTermios.INSTANCE.isRaw(MemorySegment.ofArray(pty.slaveTermios())));
            second.close();
            assertArrayEquals(before, pty.slaveTermios());
        }
    }

    @Test
    void handleCloseAfterTerminalCloseIsNoOp() throws IOException {
        try (PseudoTerminal pty = openPty()) {
            final byte[] before = pty.slaveTermios();
            final PosixTerminalProvider terminal = openTerminal(pty);
            final RawModeHandle raw = terminal.enterRawMode();
            terminal.close();
            raw.close();
            assertArrayEquals(before, pty.slaveTermios());
        }
    }

    @Test
    void enterRawModeAfterHangupThrowsIOExceptionAndLeavesNoHandle() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            pty.closeMaster();
            final String expected = "tcgetattr failed on file descriptor " + pty.slaveFd() + " (errno 5)";
            assertEquals(expected, assertThrows(IOException.class, terminal::enterRawMode).getMessage());
            assertEquals(expected, assertThrows(IOException.class, terminal::enterRawMode).getMessage());
        }
    }

    @Test
    void restoreFailureThrowsUncheckedAndHandleStaysClosed() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final PosixRawModeHandle raw = (PosixRawModeHandle) terminal.enterRawMode();
            final Thread hook = raw.shutdownHook();
            pty.closeMaster();

            final UncheckedIOException e = assertThrows(UncheckedIOException.class, raw::close);
            assertEquals("tcsetattr failed on file descriptor " + pty.slaveFd() + " (errno 5)",
                    e.getCause().getMessage());
            assertTrue(raw.isClosed());
            assertFalse(Runtime.getRuntime().removeShutdownHook(hook));

            raw.close();
            terminal.close();
            terminal.close();
        }
    }

    @Test
    void terminalCloseThrowsUncheckedWhenRestoreFailsAndStaysClosed() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final RawModeHandle raw = terminal.enterRawMode();
            pty.closeMaster();
            assertInstanceOf(IOException.class,
                    assertThrows(UncheckedIOException.class, terminal::close).getCause());
            assertThrows(IllegalStateException.class, terminal::size);
            assertEquals(-1, terminal.channel().read(new byte[1], 0, 1, Duration.ZERO));
            raw.close();
            terminal.close();
        }
    }

    @Test
    void shutdownHookRegisteredWhileActiveAndRemovedOnClose() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final PosixRawModeHandle raw = (PosixRawModeHandle) terminal.enterRawMode();
            final Thread hook = raw.shutdownHook();
            assertNotNull(hook);
            assertEquals("aether-tui-terminal-restore", hook.getName());
            assertTrue(Runtime.getRuntime().removeShutdownHook(hook));
            Runtime.getRuntime().addShutdownHook(hook);

            raw.close();
            assertFalse(Runtime.getRuntime().removeShutdownHook(hook));
        }
    }

    @Test
    void closeRunningOnTheHookThreadDoesNotRemoveItself() throws IOException, InterruptedException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final byte[] before = pty.slaveTermios();
            final PosixRawModeHandle raw = (PosixRawModeHandle) terminal.enterRawMode();
            final Thread hook = raw.shutdownHook();

            assertTimeoutPreemptively(GUARD, () -> {
                hook.start();
                hook.join();
            });

            assertTrue(raw.isClosed());
            assertArrayEquals(before, pty.slaveTermios());
            // close() running on the hook thread itself must not try to remove that very hook;
            // it is still registered with the runtime after the hook body returned.
            assertTrue(Runtime.getRuntime().removeShutdownHook(hook));
        }
    }

    @Test
    void ctrlCArrivesAsByteInRawMode() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            pty.writeToMaster(new byte[] {0x03, 0x1A, 0x1C});
            assertArrayEquals(new byte[] {0x03, 0x1A, 0x1C}, readExactly(terminal.channel(), 3));
        }
    }

    @Test
    void carriageReturnNotTranslatedInRawMode() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            pty.writeToMaster(new byte[] {'\r'});
            assertArrayEquals(new byte[] {'\r'}, readExactly(terminal.channel(), 1));
        }
    }

    @Test
    void noEchoInRawMode() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            pty.writeToMaster(new byte[] {'a', 'b', 'c'});
            assertArrayEquals(new byte[] {'a', 'b', 'c'}, readExactly(terminal.channel(), 3));
            assertEquals(0, pty.readFromMaster(16, Duration.ofMillis(100)).length);
        }
    }

    @Test
    void concurrentHandleCloseRestoresOnceWithoutDeadlock() throws Exception {
        try (PseudoTerminal pty = openPty()) {
            final byte[] before = pty.slaveTermios();
            for (int round = 0; round < 20; round++) {
                final PosixTerminalProvider terminal = openTerminal(pty);
                final PosixRawModeHandle raw = (PosixRawModeHandle) terminal.enterRawMode();
                final CountDownLatch start = new CountDownLatch(1);
                final List<Throwable> failures = new CopyOnWriteArrayList<>();
                final List<Thread> threads = new ArrayList<>();
                for (int i = 0; i < 2; i++) {
                    threads.add(Thread.ofPlatform().start(() -> {
                        try {
                            start.await();
                            raw.close();
                        } catch (Throwable t) {
                            failures.add(t);
                        }
                    }));
                }
                assertTimeoutPreemptively(GUARD, () -> {
                    start.countDown();
                    terminal.close();
                    for (final Thread thread : threads) {
                        thread.join();
                    }
                });
                assertEquals(List.of(), failures);
                assertTrue(raw.isClosed());
                assertArrayEquals(before, pty.slaveTermios());
                assertFalse(Runtime.getRuntime().removeShutdownHook(raw.shutdownHook()));
            }
        }
    }
}

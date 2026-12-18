package de.splatgames.aether.tui.terminal.internal.windows;

import de.splatgames.aether.tui.terminal.ColorDepth;
import de.splatgames.aether.tui.terminal.RawModeHandle;
import de.splatgames.aether.tui.terminal.TerminalCapabilities;
import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;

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
 * Tests of {@link WindowsTerminalProvider} and {@link WindowsRawModeHandle} against the real console:
 * opening and its failures, the output mode and code page changes and their restore, the window
 * size, raw mode and its restore, the shutdown hook, concurrent closing and Ctrl+C delivery.
 *
 * <p>Runs only on Windows and skips itself when no console can be opened, for example on a CI
 * runner without one.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
@EnabledOnOs(OS.WINDOWS)
class WindowsTerminalProviderTest {

    @NotNull
    private static final Duration GUARD = Duration.ofMinutes(2);

    @NotNull
    private static ConsoleFixture openFixture() {
        assumeTrue(ConsoleFixture.available(), "no console attached");
        return ConsoleFixture.open();
    }

    @NotNull
    private static WindowsTerminalProvider openTerminal(@NotNull final ConsoleFixture console,
                                                        @NotNull final Map<String, String> environment)
            throws IOException {
        return WindowsTerminalProvider.open(console.kernel32(), console.input(), console.output(), environment);
    }

    @NotNull
    private static WindowsTerminalProvider openTerminal(@NotNull final ConsoleFixture console)
            throws IOException {
        return openTerminal(console, Map.of());
    }

    @Test
    void openFailsOnMissingHandles() {
        try (ConsoleFixture console = openFixture()) {
            console.setOutputMode(0x3);
            console.setCodePage(437);
            final MemorySegment invalid = MemorySegment.ofAddress(-1L);

            assertEquals("standard input has no console handle", assertThrows(IOException.class,
                    () -> WindowsTerminalProvider.open(console.kernel32(), MemorySegment.NULL, console.output(),
                            Map.of())).getMessage());
            assertEquals("standard input has no console handle", assertThrows(IOException.class,
                    () -> WindowsTerminalProvider.open(console.kernel32(), invalid, console.output(),
                            Map.of())).getMessage());
            assertEquals("standard output has no console handle", assertThrows(IOException.class,
                    () -> WindowsTerminalProvider.open(console.kernel32(), console.input(), MemorySegment.NULL,
                            Map.of())).getMessage());
            assertEquals("standard output has no console handle", assertThrows(IOException.class,
                    () -> WindowsTerminalProvider.open(console.kernel32(), console.input(), invalid,
                            Map.of())).getMessage());

            assertEquals(0x3, console.outputMode());
            assertEquals(437, console.codePage());
        }
    }

    @Test
    void openEnablesVtOutputAndUtf8() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            console.setOutputMode(0x3);
            console.setCodePage(437);
            try (WindowsTerminalProvider terminal = openTerminal(console)) {
                assertEquals(0x7, console.outputMode() & 0x7);
                assertEquals(65001, console.codePage());
                assertNotNull(terminal.channel());
            }
        }
    }

    @Test
    void closeRestoresOutputModeAndCodePage() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            console.setOutputMode(0x3);
            console.setCodePage(437);
            final WindowsTerminalProvider terminal = openTerminal(console);
            terminal.close();
            assertEquals(0x3, console.outputMode());
            assertEquals(437, console.codePage());
        }
    }

    @Test
    void openLeavesAlreadyVtConsoleUntouched() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            console.setOutputMode(0x7);
            console.setCodePage(65001);
            final WindowsTerminalProvider terminal = openTerminal(console);
            assertEquals(0x7, console.outputMode());
            assertEquals(65001, console.codePage());
            // Changed behind the terminal's back: a close that restores nothing leaves these alone.
            console.setOutputMode(0x3);
            console.setCodePage(437);
            terminal.close();
            assertEquals(0x3, console.outputMode());
            assertEquals(437, console.codePage());
        }
    }

    @Test
    void sizeMatchesScreenBufferWindow() throws IOException {
        try (ConsoleFixture console = openFixture(); WindowsTerminalProvider terminal = openTerminal(console)) {
            final TerminalSize size = terminal.size();
            assertEquals(new TerminalSize(console.windowRows(), console.windowColumns()), size);
            assertFalse(size.isEmpty());
        }
    }

    @Test
    void sizeAfterCloseThrows() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            final WindowsTerminalProvider terminal = openTerminal(console);
            terminal.close();
            assertEquals("terminal is closed",
                    assertThrows(IllegalStateException.class, terminal::size).getMessage());
        }
    }

    @Test
    void capabilitiesFromGivenEnvironment() throws IOException {
        try (ConsoleFixture console = openFixture();
             WindowsTerminalProvider terminal = openTerminal(console, Map.of("COLORTERM", "truecolor"))) {
            assertEquals(ColorDepth.TRUE_COLOR, terminal.capabilities().colorDepth());
        }
    }

    @Test
    void capabilitiesAfterClose() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            final WindowsTerminalProvider terminal = openTerminal(console);
            final TerminalCapabilities before = terminal.capabilities();
            terminal.close();
            assertSame(before, terminal.capabilities());
            assertEquals(ColorDepth.BASIC_16, before.colorDepth());
        }
    }

    @Test
    void channelSameInstance() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            final WindowsTerminalProvider terminal = openTerminal(console);
            final var channel = terminal.channel();
            assertInstanceOf(WindowsRawByteChannel.class, channel);
            assertSame(channel, terminal.channel());
            terminal.close();
            assertSame(channel, terminal.channel());
        }
    }

    @Test
    void enterRawModeSetsModes() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            console.setInputMode(0x1F7);
            console.setOutputMode(0x7);
            assertEquals(0x1F7, console.inputMode());
            try (WindowsTerminalProvider terminal = openTerminal(console);
                 RawModeHandle raw = terminal.enterRawMode()) {
                assertInstanceOf(WindowsRawModeHandle.class, raw);
                assertEquals(0x3F0, console.inputMode());
                assertEquals(0xF, console.outputMode());
            }
        }
    }

    @Test
    void rawHandleCloseRestoresExactModes() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            console.setInputMode(0x1F7);
            console.setOutputMode(0x7);
            try (WindowsTerminalProvider terminal = openTerminal(console)) {
                final RawModeHandle raw = terminal.enterRawMode();
                raw.close();
                assertEquals(0x1F7, console.inputMode());
                assertEquals(0x7, console.outputMode());
            }
        }
    }

    @Test
    void enterRawModeTwiceThrows() throws IOException {
        try (ConsoleFixture console = openFixture();
             WindowsTerminalProvider terminal = openTerminal(console);
             RawModeHandle ignored = terminal.enterRawMode()) {
            assertEquals("raw mode is already active",
                    assertThrows(IllegalStateException.class, terminal::enterRawMode).getMessage());
        }
    }

    @Test
    void enterRawModeAfterCloseThrows() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            final WindowsTerminalProvider terminal = openTerminal(console);
            terminal.close();
            assertEquals("terminal is closed",
                    assertThrows(IllegalStateException.class, terminal::enterRawMode).getMessage());
        }
    }

    @Test
    void handleCloseTwiceIsNoop() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            console.setInputMode(0x1F7);
            try (WindowsTerminalProvider terminal = openTerminal(console)) {
                final RawModeHandle raw = terminal.enterRawMode();
                raw.close();
                assertEquals(0x1F7, console.inputMode());
                console.setInputMode(0x1F1);
                raw.close();
                assertEquals(0x1F1, console.inputMode());
            }
        }
    }

    @Test
    void terminalCloseClosesActiveHandle() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            console.setInputMode(0x1F7);
            console.setOutputMode(0x7);
            final WindowsTerminalProvider terminal = openTerminal(console);
            final WindowsRawModeHandle raw = (WindowsRawModeHandle) terminal.enterRawMode();
            terminal.close();
            assertTrue(raw.isClosed());
            assertEquals(0x1F7, console.inputMode());
            assertEquals(0x7, console.outputMode());
            assertThrows(IllegalStateException.class, terminal::enterRawMode);
            console.setInputMode(0x1F1);
            raw.close();
            assertEquals(0x1F1, console.inputMode());
        }
    }

    @Test
    void newRawModeAfterHandleClosed() throws IOException {
        try (ConsoleFixture console = openFixture(); WindowsTerminalProvider terminal = openTerminal(console)) {
            terminal.enterRawMode().close();
            try (RawModeHandle second = terminal.enterRawMode()) {
                assertEquals(0x200, console.inputMode() & 0x207);
            }
        }
    }

    @Test
    void shutdownHookRegisteredAndRemoved() throws IOException {
        try (ConsoleFixture console = openFixture(); WindowsTerminalProvider terminal = openTerminal(console)) {
            final WindowsRawModeHandle raw = (WindowsRawModeHandle) terminal.enterRawMode();
            final Thread hook = raw.shutdownHook();
            assertNotNull(hook);
            assertEquals("aether-tui-terminal-restore", hook.getName());
            raw.close();
            assertSame(hook, raw.shutdownHook());
            assertFalse(Runtime.getRuntime().removeShutdownHook(hook));
        }
    }

    @Test
    void concurrentCloseDoesNotDeadlock() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            console.setInputMode(0x1F7);
            final WindowsTerminalProvider terminal = openTerminal(console);
            final RawModeHandle raw = terminal.enterRawMode();
            final CountDownLatch start = new CountDownLatch(1);
            final List<Throwable> failures = new CopyOnWriteArrayList<>();
            assertTimeoutPreemptively(GUARD, () -> {
                final Thread first = Thread.ofPlatform().start(() -> {
                    try {
                        start.await();
                        terminal.close();
                    } catch (Throwable t) {
                        failures.add(t);
                    }
                });
                final Thread second = Thread.ofPlatform().start(() -> {
                    try {
                        start.await();
                        raw.close();
                    } catch (Throwable t) {
                        failures.add(t);
                    }
                });
                start.countDown();
                first.join();
                second.join();
            });
            assertEquals(List.of(), failures);
            assertEquals(0x1F7, console.inputMode());
        }
    }

    @Test
    void closeReportsOutputModeRestoreFailureWhenHandleIsInvalid() throws IOException {
        try (ConsoleFixture primary = openFixture()) {
            primary.setOutputMode(0x3);
            primary.setCodePage(437);
            final ConsoleFixture doomed = ConsoleFixture.open();
            final WindowsTerminalProvider terminal = openTerminal(doomed);
            // Breaks the handle terminal.close() must restore the output mode through, without
            // touching the primary fixture that restores the real console afterward.
            // SetConsoleOutputCP takes no handle, so the earlier code page restore still succeeds;
            // this is the only restore step a broken handle can make fail.
            doomed.invalidateOutputHandle();
            final UncheckedIOException failure = assertThrows(UncheckedIOException.class, terminal::close);
            assertTrue(failure.getCause().getMessage()
                    .contains("SetConsoleMode failed on the console output handle"));
            assertEquals(0, failure.getCause().getSuppressed().length);
            doomed.closeSurvivingHandles();
        }
    }

    @Test
    void rawHandleCloseReportsFailureWhenRestoreFails() throws IOException {
        try (ConsoleFixture primary = openFixture()) {
            primary.setInputMode(0x1F7);
            final ConsoleFixture doomed = ConsoleFixture.open();
            final WindowsTerminalProvider terminal = openTerminal(doomed);
            final WindowsRawModeHandle raw = (WindowsRawModeHandle) terminal.enterRawMode();
            // Breaks both handles the handle must restore, so both SetConsoleMode calls fail.
            doomed.invalidateInputHandle();
            doomed.invalidateOutputHandle();
            final UncheckedIOException failure = assertThrows(UncheckedIOException.class, raw::close);
            assertTrue(failure.getCause().getMessage()
                    .contains("SetConsoleMode failed on the console input handle"));
            assertEquals(1, failure.getCause().getSuppressed().length);
            assertTrue(failure.getCause().getSuppressed()[0].getMessage()
                    .contains("SetConsoleMode failed on the console output handle"));
            assertTrue(raw.isClosed());
            doomed.closeSurvivingHandles();
        }
    }

    @Test
    void ctrlCArrivesAsByteInRawMode() throws IOException {
        try (ConsoleFixture console = openFixture();
             WindowsTerminalProvider terminal = openTerminal(console)) {
            console.flush();
            try (RawModeHandle ignored = terminal.enterRawMode(); Arena arena = Arena.ofConfined()) {
                final MemorySegment records = InputRecords.allocate(arena, 2);
                InputRecords.putKey(records, 0, true, 1, 0x43, (char) 0x03, 0x0008);
                InputRecords.putKey(records, 1, false, 1, 0x43, (char) 0x03, 0x0008);
                console.inject(records, 2);
                final byte[] buffer = new byte[8];
                final int n = assertTimeoutPreemptively(GUARD, () -> {
                    int read;
                    do {
                        read = terminal.channel().read(buffer, 0, buffer.length, Duration.ofSeconds(1));
                    } while (read == 0);
                    return read;
                });
                assertTrue(n >= 1);
                assertEquals(0x03, buffer[0] & 0xFF);
            }
        }
    }
}

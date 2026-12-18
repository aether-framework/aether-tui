package de.splatgames.aether.tui.terminal.internal.windows;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.nio.channels.ClosedChannelException;
import java.time.Duration;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Tests of {@link WindowsRawByteChannel} against the real console: timed reads on an empty buffer,
 * injected key records, non-key records, multi-byte characters, the read cap, the argument checks,
 * closing, and writes checked through the screen contents.
 *
 * <p>Runs only on Windows and skips itself when no console can be opened. Input is injected with
 * {@code WriteConsoleInputW} outside raw mode, where the console stores the records unchanged.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
@EnabledOnOs(OS.WINDOWS)
class WindowsRawByteChannelTest {

    @NotNull
    private static final Duration GUARD = Duration.ofMinutes(2);

    @NotNull
    private static final Duration WAIT = Duration.ofSeconds(60);

    @NotNull
    private static ConsoleFixture openFixture() {
        assumeTrue(ConsoleFixture.available(), "no console attached");
        final ConsoleFixture console = ConsoleFixture.open();
        console.setInputMode(0x1F7);
        console.flush();
        return console;
    }

    @NotNull
    private static WindowsRawByteChannel channelOf(@NotNull final ConsoleFixture console) {
        return new WindowsRawByteChannel(console.kernel32(), console.input(), console.output());
    }

    private static void injectKeys(@NotNull final ConsoleFixture console, @NotNull final char... units) {
        try (Arena arena = Arena.ofConfined()) {
            final MemorySegment records = InputRecords.allocate(arena, units.length * 2);
            for (int i = 0; i < units.length; i++) {
                InputRecords.putKey(records, 2 * i, true, 1, 0, units[i], 0);
                InputRecords.putKey(records, 2 * i + 1, false, 1, 0, units[i], 0);
            }
            console.inject(records, units.length * 2);
        }
    }

    @NotNull
    private static byte[] readExactly(@NotNull final WindowsRawByteChannel channel, final int count,
                                      final int chunk) {
        return assertTimeoutPreemptively(GUARD, () -> {
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            final byte[] buffer = new byte[chunk];
            while (out.size() < count) {
                final int n = channel.read(buffer, 0, Math.min(chunk, count - out.size()), WAIT);
                if (n < 0) {
                    throw new AssertionError("channel closed after " + out.size() + " bytes");
                }
                out.write(buffer, 0, n);
            }
            return out.toByteArray();
        });
    }

    @NotNull
    private static byte[] bytes(@NotNull final int... values) {
        final byte[] result = new byte[values.length];
        for (int i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }

    @Test
    void readZeroTimeoutOnEmptyInputReturnsZero() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            assertEquals(0, channelOf(console).read(new byte[8], 0, 8, Duration.ZERO));
        }
    }

    @Test
    void readTimesOutWithZero() {
        try (ConsoleFixture console = openFixture()) {
            final WindowsRawByteChannel channel = channelOf(console);
            final int n = assertTimeoutPreemptively(GUARD,
                    () -> channel.read(new byte[8], 0, 8, Duration.ofMillis(50)));
            assertEquals(0, n);
        }
    }

    @Test
    void readReportsWaitForSingleObjectFailure() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            final ConsoleFixture doomed = ConsoleFixture.open();
            // An invalid handle makes WaitForSingleObject itself fail (ERROR_INVALID_HANDLE),
            // which a signal or a real timeout can never produce.
            doomed.invalidateInputHandle();
            final WindowsRawByteChannel channel = channelOf(doomed);
            final IOException failure = assertThrows(IOException.class,
                    () -> channel.read(new byte[8], 0, 8, Duration.ofMillis(50)));
            assertTrue(failure.getMessage().contains("WaitForSingleObject failed on the console input handle"));
            doomed.closeSurvivingHandles();
        }
    }

    @Test
    void readReturnsMinusOneWhenClosedDuringWait() throws Exception {
        // Whether the reader already waits when the channel is closed cannot be observed from outside, so
        // the scenario is repeated: every attempt must end with -1, and at least one must have waited for
        // the timeout (a read that took the closed check before the wait returns in microseconds).
        final Duration readTimeout = Duration.ofMillis(300);
        boolean waitObserved = false;
        for (int attempt = 0; attempt < 20 && !waitObserved; attempt++) {
            try (ConsoleFixture console = openFixture()) {
                final WindowsRawByteChannel channel = channelOf(console);
                final CountDownLatch started = new CountDownLatch(1);
                final AtomicReference<Object> result = new AtomicReference<>();
                final AtomicLong elapsedNanos = new AtomicLong();
                final Thread reader = Thread.ofPlatform().start(() -> {
                    final long begin = System.nanoTime();
                    started.countDown();
                    try {
                        result.set(channel.read(new byte[8], 0, 8, readTimeout));
                    } catch (IOException e) {
                        result.set(e);
                    } finally {
                        elapsedNanos.set(System.nanoTime() - begin);
                    }
                });
                started.await();
                // System calls on the console give the reader time to get from the latch into its wait.
                for (int i = 0; i < 50; i++) {
                    console.pendingEvents();
                }
                channel.markClosed();
                assertTimeoutPreemptively(GUARD, () -> reader.join());
                assertEquals(-1, result.get());
                waitObserved = elapsedNanos.get() >= Duration.ofMillis(150).toNanos();
            }
        }
        assertTrue(waitObserved, "no attempt observed a read that waited before the channel was closed");
    }

    @Test
    void readsInjectedAscii() {
        try (ConsoleFixture console = openFixture()) {
            final WindowsRawByteChannel channel = channelOf(console);
            injectKeys(console, 'h', 'i');
            assertArrayEquals(bytes(0x68, 0x69), readExactly(channel, 2, 16));
        }
    }

    @Test
    void readConsumesNonKeyRecordsAndReturnsZero() throws IOException {
        try (ConsoleFixture console = openFixture(); Arena arena = Arena.ofConfined()) {
            final WindowsRawByteChannel channel = channelOf(console);
            final MemorySegment records = InputRecords.allocate(arena, 2);
            InputRecords.putWindowBufferSize(records, 0, (short) 80, (short) 24);
            InputRecords.putEventType(records, 1, (short) 0x0010);
            console.inject(records, 2);
            assertEquals(0, channel.read(new byte[8], 0, 8, WAIT));
            assertEquals(0, console.pendingEvents());
        }
    }

    @Test
    void readsSurrogatePair() {
        try (ConsoleFixture console = openFixture()) {
            final WindowsRawByteChannel channel = channelOf(console);
            injectKeys(console, '\uD83D', '\uDE00');
            assertArrayEquals(bytes(0xF0, 0x9F, 0x98, 0x80), readExactly(channel, 4, 16));
        }
    }

    @Test
    void readsMultiByteCharWithLengthOne() {
        try (ConsoleFixture console = openFixture()) {
            final WindowsRawByteChannel channel = channelOf(console);
            injectKeys(console, '\u20AC');
            assertArrayEquals(bytes(0xE2, 0x82, 0xAC), readExactly(channel, 3, 1));
        }
    }

    @Test
    void pendingBytesReturnedWithoutWaiting() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            final WindowsRawByteChannel channel = channelOf(console);
            injectKeys(console, '\u20AC');
            final byte[] one = new byte[1];
            assertEquals(1, assertTimeoutPreemptively(GUARD, () -> {
                int n;
                do {
                    n = channel.read(one, 0, 1, WAIT);
                } while (n == 0);
                return n;
            }));
            assertEquals((byte) 0xE2, one[0]);
            assertEquals(1, channel.read(one, 0, 1, Duration.ZERO));
            assertEquals((byte) 0x82, one[0]);
            assertEquals(1, channel.read(one, 0, 1, Duration.ZERO));
            assertEquals((byte) 0xAC, one[0]);
        }
    }

    @Test
    void readCapsAtLength() throws IOException {
        try (ConsoleFixture console = openFixture(); Arena arena = Arena.ofConfined()) {
            final WindowsRawByteChannel channel = channelOf(console);
            final char[] units = "abcdefghij".toCharArray();
            console.inject(InputRecords.keys(arena, units), units.length);
            final byte[] buffer = new byte[10];
            Arrays.fill(buffer, (byte) 9);
            assertEquals(4, channel.read(buffer, 0, 4, WAIT));
            assertArrayEquals(bytes(0x61, 0x62, 0x63, 0x64, 9, 9, 9, 9, 9, 9), buffer);
            assertEquals(6, console.pendingEvents());
            assertArrayEquals(bytes(0x65, 0x66, 0x67, 0x68, 0x69, 0x6A), readExactly(channel, 6, 4));
        }
    }

    @Test
    void readArgumentChecksInOrder() {
        try (ConsoleFixture console = openFixture()) {
            final WindowsRawByteChannel channel = channelOf(console);
            final Duration negative = Duration.ofMillis(-1);
            assertEquals("buffer", assertThrows(NullPointerException.class,
                    () -> channel.read(null, -1, -1, null)).getMessage());
            assertEquals("timeout", assertThrows(NullPointerException.class,
                    () -> channel.read(new byte[4], -1, -1, null)).getMessage());
            assertThrows(IndexOutOfBoundsException.class, () -> channel.read(new byte[4], 3, 2, negative));
            assertEquals("timeout must not be negative: PT-0.001S", assertThrows(IllegalArgumentException.class,
                    () -> channel.read(new byte[4], 0, 4, negative)).getMessage());
        }
    }

    @Test
    void readZeroLengthDoesNotConsumeInput() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            final WindowsRawByteChannel channel = channelOf(console);
            injectKeys(console, 'a');
            assertEquals(2, console.pendingEvents());
            assertEquals(0, channel.read(new byte[4], 4, 0, WAIT));
            assertEquals(2, console.pendingEvents());
        }
    }

    @Test
    void readAfterCloseReturnsMinusOne() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            final WindowsRawByteChannel channel = channelOf(console);
            injectKeys(console, '\u20AC');
            assertEquals(1, assertTimeoutPreemptively(GUARD, () -> {
                int n;
                do {
                    n = channel.read(new byte[1], 0, 1, WAIT);
                } while (n == 0);
                return n;
            }));
            channel.markClosed();
            assertEquals(-1, channel.read(new byte[4], 0, 4, Duration.ZERO));
            assertEquals(-1, channel.read(new byte[4], 0, 0, Duration.ZERO));
        }
    }

    @Test
    void writeAfterCloseThrowsClosedChannel() {
        try (ConsoleFixture console = openFixture()) {
            final WindowsRawByteChannel channel = channelOf(console);
            channel.markClosed();
            assertThrows(ClosedChannelException.class, () -> channel.write(new byte[] {'x'}, 0, 1));
        }
    }

    @Test
    void writeZeroLength() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            final ConsoleFixture.Cursor before = console.cursor();
            channelOf(console).write(new byte[4], 4, 0);
            assertEquals(before, console.cursor());
        }
    }

    @Test
    void writeRangeChecks() {
        try (ConsoleFixture console = openFixture()) {
            final WindowsRawByteChannel channel = channelOf(console);
            assertEquals("buffer", assertThrows(NullPointerException.class,
                    () -> channel.write(null, 0, 0)).getMessage());
            assertThrows(IndexOutOfBoundsException.class, () -> channel.write(new byte[4], -1, 1));
            assertThrows(IndexOutOfBoundsException.class, () -> channel.write(new byte[4], 0, -1));
            assertThrows(IndexOutOfBoundsException.class, () -> channel.write(new byte[4], 3, 2));
        }
    }

    @Test
    void writeReportsWriteFileFailure() {
        try (ConsoleFixture console = openFixture()) {
            final ConsoleFixture doomed = ConsoleFixture.open();
            doomed.invalidateOutputHandle();
            final WindowsRawByteChannel channel = channelOf(doomed);
            final IOException failure = assertThrows(IOException.class,
                    () -> channel.write(new byte[] {'x'}, 0, 1));
            assertTrue(failure.getMessage().contains("WriteFile failed on the console output handle"));
            doomed.closeSurvivingHandles();
        }
    }

    @Test
    void writeUtf8ShowsCharacter() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            console.setOutputMode(0x7);
            console.setCodePage(65001);
            channelOf(console).write(bytes('\r', 0xC3, 0xA9), 0, 3);
            final ConsoleFixture.Cursor cursor = console.cursor();
            assertEquals(1, cursor.x());
            assertEquals("\u00E9", console.readScreen(0, cursor.y(), 1));
        }
    }

    @Test
    void writeSplitUtf8AcrossCalls() throws IOException {
        try (ConsoleFixture console = openFixture()) {
            console.setOutputMode(0x7);
            console.setCodePage(65001);
            final WindowsRawByteChannel channel = channelOf(console);
            channel.write(bytes('\r', 0xC3), 0, 2);
            channel.write(bytes(0xA9), 0, 1);
            final ConsoleFixture.Cursor cursor = console.cursor();
            assertEquals("\u00E9", console.readScreen(0, cursor.y(), 1));
        }
    }

    @Test
    void writeLargeBuffer() {
        try (ConsoleFixture console = openFixture()) {
            final WindowsRawByteChannel channel = channelOf(console);
            final byte[] buffer = new byte[8194];
            Arrays.fill(buffer, (byte) 'x');
            buffer[8192] = '\r';
            buffer[8193] = '\n';
            assertTimeoutPreemptively(GUARD, () -> channel.write(buffer, 0, buffer.length));
            assertEquals(0, console.cursor().x());
        }
    }
}

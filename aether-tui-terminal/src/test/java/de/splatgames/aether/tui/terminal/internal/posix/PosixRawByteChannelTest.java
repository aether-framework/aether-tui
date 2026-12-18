package de.splatgames.aether.tui.terminal.internal.posix;

import de.splatgames.aether.tui.terminal.RawByteChannel;
import de.splatgames.aether.tui.terminal.RawModeHandle;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.channels.ClosedChannelException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.Map;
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
 * Tests of {@link PosixRawByteChannel}: reads with and without pending input, offsets and short
 * reads, the argument checks, the read cap, end of input after a hang-up, the interaction of
 * {@code close} with a waiting read, complete and ordered writes including a non-blocking
 * descriptor, and the conversion of read timeouts to {@code poll} milliseconds.
 *
 * <p>The channel is exercised through a {@link PosixTerminalProvider} on a {@link PseudoTerminal};
 * the tests skip themselves where the pseudo terminal helpers are not supported.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
@ApiStatus.Internal
class PosixRawByteChannelTest {

    @NotNull
    private static final Duration GUARD = Duration.ofMinutes(2);

    @NotNull
    private static final Duration WAIT = Duration.ofSeconds(60);

    @NotNull
    private static PseudoTerminal openPty() throws IOException {
        assumeTrue(PseudoTerminal.supported());
        return PseudoTerminal.open(24, 80);
    }

    @NotNull
    private static PosixTerminalProvider openTerminal(@NotNull final PseudoTerminal pty) throws IOException {
        return PosixTerminalProvider.open(LinuxTermios.INSTANCE, pty.slaveFd(), pty.slaveFd(), Map.of());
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

    @NotNull
    private static byte[] readMasterExactly(@NotNull final PseudoTerminal pty, final int count) {
        return assertTimeoutPreemptively(GUARD, () -> {
            final ByteArrayOutputStream out = new ByteArrayOutputStream();
            while (out.size() < count) {
                out.write(pty.readFromMaster(count - out.size(), WAIT));
            }
            return out.toByteArray();
        });
    }

    @Test
    void zeroTimeoutWithoutInputReturnsZero() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            assertEquals(0, terminal.channel().read(new byte[8], 0, 8, Duration.ZERO));
        }
    }

    @Test
    void readReturnsExactBytesIncludingHighAndZeroBytes() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            pty.writeToMaster(new byte[] {0x00, (byte) 0x80, (byte) 0xFF, 0x41, 0x16, 0x1B});
            assertArrayEquals(new byte[] {0x00, (byte) 0x80, (byte) 0xFF, 0x41, 0x16, 0x1B},
                    readExactly(terminal.channel(), 6));
        }
    }

    @Test
    void readHonorsOffsetAndLeavesRestUntouched() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            pty.writeToMaster(new byte[] {'a', 'b'});
            final byte[] buffer = new byte[10];
            Arrays.fill(buffer, (byte) 0x55);
            final int n = assertTimeoutPreemptively(GUARD,
                    () -> terminal.channel().read(buffer, 3, 4, WAIT));
            assertEquals(2, n);
            assertArrayEquals(new byte[] {0x55, 0x55, 0x55, 'a', 'b', 0x55, 0x55, 0x55, 0x55, 0x55}, buffer);
        }
    }

    @Test
    void shortReadLeavesRemainderForNextRead() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            pty.writeToMaster(new byte[] {'a', 'b', 'c', 'd', 'e', 'f'});
            assertArrayEquals(new byte[] {'a', 'b'}, readExactly(terminal.channel(), 2));
            assertArrayEquals(new byte[] {'c', 'd', 'e', 'f'}, readExactly(terminal.channel(), 4));
            assertEquals(0, terminal.channel().read(new byte[8], 0, 8, Duration.ZERO));
        }
    }

    @Test
    void escapeSplitAcrossWritesIsReturnedAsWritten() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            final byte[] buffer = new byte[16];
            pty.writeToMaster(new byte[] {0x1B});
            final int first = assertTimeoutPreemptively(GUARD,
                    () -> terminal.channel().read(buffer, 0, buffer.length, WAIT));
            assertEquals(1, first);
            assertEquals(0x1B, buffer[0]);

            pty.writeToMaster(new byte[] {'[', 'A'});
            assertArrayEquals(new byte[] {'[', 'A'}, readExactly(terminal.channel(), 2));
        }
    }

    @Test
    void zeroLengthReadReturnsZero() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            pty.writeToMaster(new byte[] {'x'});
            assertEquals(0, terminal.channel().read(new byte[4], 4, 0, WAIT));
            assertArrayEquals(new byte[] {'x'}, readExactly(terminal.channel(), 1));
        }
    }

    @Test
    void readBoundsViolationThrowsIoobe() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final RawByteChannel channel = terminal.channel();
            final byte[] buffer = new byte[4];
            assertThrows(IndexOutOfBoundsException.class, () -> channel.read(buffer, -1, 1, Duration.ZERO));
            assertThrows(IndexOutOfBoundsException.class, () -> channel.read(buffer, 0, -1, Duration.ZERO));
            assertThrows(IndexOutOfBoundsException.class, () -> channel.read(buffer, 2, 3, Duration.ZERO));
            assertThrows(IndexOutOfBoundsException.class, () -> channel.read(buffer, 5, 0, Duration.ZERO));
            terminal.close();
            assertThrows(IndexOutOfBoundsException.class, () -> channel.read(buffer, 2, 3, Duration.ZERO));
        }
    }

    @Test
    void readNullsThrowNpe() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final RawByteChannel channel = terminal.channel();
            assertEquals("buffer",
                    assertThrows(NullPointerException.class, () -> channel.read(null, 0, 0, Duration.ZERO))
                            .getMessage());
            assertEquals("timeout",
                    assertThrows(NullPointerException.class, () -> channel.read(new byte[1], 0, 1, null))
                            .getMessage());
        }
    }

    @Test
    void negativeTimeoutThrowsIae() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            assertThrows(IllegalArgumentException.class,
                    () -> terminal.channel().read(new byte[1], 0, 1, Duration.ofNanos(-1)));
        }
    }

    @Test
    void hugeTimeoutWithPendingDataReturnsImmediately() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            pty.writeToMaster(new byte[] {'z'});
            final byte[] buffer = new byte[4];
            final int n = assertTimeoutPreemptively(GUARD,
                    () -> terminal.channel().read(buffer, 0, buffer.length, Duration.ofSeconds(Long.MAX_VALUE)));
            assertEquals(1, n);
            assertEquals('z', buffer[0]);
        }
    }

    @Test
    void readCapsAtMaxRead(@TempDir @NotNull final Path directory) throws IOException {
        assumeTrue(PseudoTerminal.supported());
        // A regular file always has all its bytes available, unlike a terminal whose line
        // discipline buffers only a few kilobytes, so it shows the cap itself.
        final byte[] content = new byte[100_000];
        for (int i = 0; i < content.length; i++) {
            content[i] = (byte) (i * 7);
        }
        final Path file = Files.write(directory.resolve("input.bin"), content);
        final int fd = PseudoTerminal.openReadOnly(file);
        try {
            final PosixRawByteChannel channel =
                    new PosixRawByteChannel(new LibC(LinuxTermios.INSTANCE), LinuxTermios.INSTANCE, fd, fd);
            final byte[] buffer = new byte[1 << 20];
            assertEquals(65536, channel.read(buffer, 0, buffer.length, Duration.ZERO));
            assertArrayEquals(Arrays.copyOf(content, 65536), Arrays.copyOf(buffer, 65536));
            assertEquals(0, buffer[65536]);
            assertEquals(34464, channel.read(buffer, 1, buffer.length - 1, Duration.ZERO));
            assertArrayEquals(Arrays.copyOfRange(content, 65536, 100_000), Arrays.copyOfRange(buffer, 1, 34465));
            assertEquals(-1, channel.read(buffer, 0, buffer.length, Duration.ZERO));
        } finally {
            PseudoTerminal.closeFd(fd);
        }
    }

    @Test
    void readAfterHangupReturnsMinusOne() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            pty.closeMaster();
            final int n = assertTimeoutPreemptively(GUARD,
                    () -> terminal.channel().read(new byte[8], 0, 8, WAIT));
            assertEquals(-1, n);
            assertThrows(java.io.UncheckedIOException.class, raw::close);
        }
    }

    @Test
    void readAfterCloseReturnsMinusOneEvenWithData() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            terminal.enterRawMode();
            pty.writeToMaster(new byte[] {'x'});
            terminal.close();
            assertEquals(-1, terminal.channel().read(new byte[8], 0, 8, WAIT));
            assertEquals(-1, terminal.channel().read(new byte[8], 0, 0, WAIT));
        }
    }

    /**
     * Lets a background reader thread get past the volatile {@code closed} check and into the
     * blocking {@code poll} call before the calling thread proceeds.
     *
     * <p>A {@link CountDownLatch} signaled at the very start of the reader only proves the OS has
     * scheduled the thread; the handful of bytecodes of {@code read}'s argument checks the reader
     * still has to execute afterwards is not reliably slower than the caller's own next steps. A
     * handful of real {@code tcgetattr} round trips (each a full syscall, orders of magnitude
     * slower than those checks) closes that gap without a fixed sleep.</p>
     *
     * @param started the latch the reader counts down first; must not be {@code null}
     * @param pty     the pseudo terminal used for the round trips; must not be {@code null}
     * @throws InterruptedException if the calling thread is interrupted while waiting for the latch
     * @throws IOException          if a {@code tcgetattr} round trip fails
     */
    private static void letReaderReachPoll(@NotNull final CountDownLatch started, @NotNull final PseudoTerminal pty)
            throws InterruptedException, IOException {
        started.await();
        for (int i = 0; i < 50; i++) {
            pty.slaveTermios();
        }
    }

    @Test
    void closeWhileWaitingForTimeoutEndsReadWithMinusOne() throws Exception {
        // Whether the reader is already inside poll when close() runs cannot be observed from outside, so
        // the scenario is repeated: every attempt must end with -1, and at least one must have waited in
        // poll for the timeout (a read that took the "already closed" shortcut returns in microseconds).
        boolean waitObserved = false;
        for (int attempt = 0; attempt < 20 && !waitObserved; attempt++) {
            try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
                 RawModeHandle raw = terminal.enterRawMode()) {
                assertEquals(0, terminal.channel().read(new byte[8], 0, 8, Duration.ZERO));
                final Duration readTimeout = Duration.ofMillis(300);
                final CountDownLatch started = new CountDownLatch(1);
                final AtomicReference<Object> result = new AtomicReference<>();
                final AtomicLong elapsedNanos = new AtomicLong();
                final Thread reader = Thread.ofPlatform().start(() -> {
                    final long begin = System.nanoTime();
                    started.countDown();
                    try {
                        result.set(terminal.channel().read(new byte[8], 0, 8, readTimeout));
                    } catch (IOException e) {
                        result.set(e);
                    } finally {
                        elapsedNanos.set(System.nanoTime() - begin);
                    }
                });
                letReaderReachPoll(started, pty);
                terminal.close();
                assertTimeoutPreemptively(GUARD, () -> reader.join());
                assertEquals(-1, result.get());
                waitObserved = elapsedNanos.get() >= Duration.ofMillis(150).toNanos();
            }
        }
        assertTrue(waitObserved, "no attempt observed a read that waited in poll before the channel was closed");
    }

    @Test
    void closeWhileWaitingThenDataArrivingEndsReadWithMinusOneWithoutConsumingIt() throws Exception {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            final CountDownLatch started = new CountDownLatch(1);
            final AtomicReference<Object> result = new AtomicReference<>();
            // Far beyond GUARD, so a read that ends within GUARD was ended by the byte, not by its timeout.
            final Duration readTimeout = GUARD.multipliedBy(5);
            final Thread reader = Thread.ofPlatform().start(() -> {
                started.countDown();
                try {
                    result.set(terminal.channel().read(new byte[8], 0, 8, readTimeout));
                } catch (IOException e) {
                    result.set(e);
                }
            });
            letReaderReachPoll(started, pty);
            terminal.close();
            // terminal.close() restores the original, canonical (ICANON) mode, in which the line
            // discipline withholds input from poll until a line is complete; a newline is needed
            // for the write below to make the descriptor readable at all.
            pty.writeToMaster(new byte[] {'x', '\n'});
            // The read must return because poll saw the byte arrive, not because its timeout elapsed;
            // only that proves it reached the closed check that runs after poll reports readiness,
            // leaving the byte unread.
            assertTimeoutPreemptively(GUARD, () -> reader.join());
            assertEquals(-1, result.get());
        }
    }

    @Test
    void cookedModePartialLineDoesNotBlock() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            pty.writeToMaster(new byte[] {'h', 'i'});
            final int n = assertTimeoutPreemptively(GUARD,
                    () -> terminal.channel().read(new byte[8], 0, 8, Duration.ofMillis(50)));
            assertEquals(0, n);
        }
    }

    @Test
    void writeReachesMasterExactly() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            final byte[] bytes = {'-', 'a', '\n', 'b', 0x00, (byte) 0x80, (byte) 0xFF, '-'};
            terminal.channel().write(bytes, 1, 6);
            assertArrayEquals(new byte[] {'a', '\n', 'b', 0x00, (byte) 0x80, (byte) 0xFF},
                    readMasterExactly(pty, 6));
            assertEquals(0, pty.readFromMaster(16, Duration.ofMillis(50)).length);
        }
    }

    @Test
    void zeroLengthWriteIsNoOp() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            terminal.channel().write(new byte[4], 4, 0);
            terminal.channel().write(new byte[0], 0, 0);
            assertEquals(0, pty.readFromMaster(16, Duration.ofMillis(50)).length);
        }
    }

    @Test
    void writeBoundsViolationThrowsIoobe() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            final RawByteChannel channel = terminal.channel();
            final byte[] buffer = new byte[4];
            assertThrows(IndexOutOfBoundsException.class, () -> channel.write(buffer, -1, 1));
            assertThrows(IndexOutOfBoundsException.class, () -> channel.write(buffer, 0, -1));
            assertThrows(IndexOutOfBoundsException.class, () -> channel.write(buffer, 3, 2));
            assertEquals("buffer",
                    assertThrows(NullPointerException.class, () -> channel.write(null, 0, 0)).getMessage());
            terminal.close();
            assertThrows(IndexOutOfBoundsException.class, () -> channel.write(buffer, 3, 2));
        }
    }

    @Test
    void writeAfterCloseThrowsClosedChannelException() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            terminal.close();
            assertThrows(ClosedChannelException.class, () -> terminal.channel().write(new byte[] {'x'}, 0, 1));
            assertThrows(ClosedChannelException.class, () -> terminal.channel().write(new byte[0], 0, 0));
        }
    }

    @Test
    void writeAfterHangupThrowsIOException() throws IOException {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty)) {
            pty.closeMaster();
            final IOException e = assertThrows(IOException.class,
                    () -> terminal.channel().write(new byte[] {'x'}, 0, 1));
            assertEquals("write failed on file descriptor " + pty.slaveFd() + " (errno 5)", e.getMessage());
        }
    }

    @Test
    void largeWriteArrivesCompleteInOrder() throws Exception {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            final byte[] bytes = new byte[1 << 20];
            for (int i = 0; i < bytes.length; i++) {
                bytes[i] = (byte) (i * 31 + (i >>> 8));
            }
            final AtomicReference<Object> drained = new AtomicReference<>();
            final Thread drainer = Thread.ofPlatform().start(() -> {
                try {
                    final ByteArrayOutputStream out = new ByteArrayOutputStream();
                    while (out.size() < bytes.length) {
                        final byte[] chunk = pty.readFromMaster(1 << 16, WAIT);
                        if (chunk.length == 0) {
                            break;
                        }
                        out.write(chunk);
                    }
                    drained.set(out.toByteArray());
                } catch (IOException e) {
                    drained.set(e);
                }
            });
            assertTimeoutPreemptively(GUARD, () -> {
                terminal.channel().write(bytes, 0, bytes.length);
                drainer.join();
            });
            assertArrayEquals(bytes, (byte[]) drained.get());
        }
    }

    @Test
    void writeWaitsForPollOutWhenDescriptorIsNonBlocking() throws Exception {
        try (PseudoTerminal pty = openPty(); PosixTerminalProvider terminal = openTerminal(pty);
             RawModeHandle raw = terminal.enterRawMode()) {
            // As another process holding the same open file description might do; the write
            // below fills the pty's small buffer within a few kilobytes and must then wait for
            // POLLOUT instead of returning EAGAIN to the caller.
            pty.setSlaveNonBlocking();
            final byte[] bytes = new byte[1 << 20];
            for (int i = 0; i < bytes.length; i++) {
                bytes[i] = (byte) (i * 31 + (i >>> 8));
            }
            final AtomicReference<Object> drained = new AtomicReference<>();
            final Thread drainer = Thread.ofPlatform().start(() -> {
                try {
                    final ByteArrayOutputStream out = new ByteArrayOutputStream();
                    while (out.size() < bytes.length) {
                        final byte[] chunk = pty.readFromMaster(1 << 12, WAIT);
                        if (chunk.length == 0) {
                            break;
                        }
                        out.write(chunk);
                    }
                    drained.set(out.toByteArray());
                } catch (IOException e) {
                    drained.set(e);
                }
            });
            assertTimeoutPreemptively(GUARD, () -> {
                terminal.channel().write(bytes, 0, bytes.length);
                drainer.join();
            });
            assertArrayEquals(bytes, (byte[]) drained.get());
        }
    }

    @Test
    void toPollTimeoutRoundsUpAndClamps() {
        assertEquals(0, PosixRawByteChannel.toPollTimeout(Duration.ZERO));
        assertEquals(1, PosixRawByteChannel.toPollTimeout(Duration.ofNanos(1)));
        assertEquals(1, PosixRawByteChannel.toPollTimeout(Duration.ofMillis(1)));
        assertEquals(2, PosixRawByteChannel.toPollTimeout(Duration.ofMillis(1).plusNanos(1)));
        assertEquals(100, PosixRawByteChannel.toPollTimeout(Duration.ofMillis(100)));
        assertEquals(2147483647, PosixRawByteChannel.toPollTimeout(Duration.ofMillis(2147483646).plusNanos(1)));
        assertEquals(2147483647, PosixRawByteChannel.toPollTimeout(Duration.ofMillis(2147483647)));
        assertEquals(2147483647, PosixRawByteChannel.toPollTimeout(Duration.ofMillis(2147483648L)));
        assertEquals(2147483647, PosixRawByteChannel.toPollTimeout(Duration.ofSeconds(Long.MAX_VALUE)));
    }
}

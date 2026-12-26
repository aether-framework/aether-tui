package de.splatgames.aether.tui.core;

import de.splatgames.aether.tui.terminal.ColorDepth;
import de.splatgames.aether.tui.terminal.RawByteChannel;
import de.splatgames.aether.tui.terminal.RawModeHandle;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.terminal.TerminalCapabilities;
import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;
import org.jetbrains.annotations.Unmodifiable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.channels.ClosedChannelException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * An in-memory terminal. Input is a queue of byte chunks: a zero-length chunk is end of input and
 * {@link #queueTimeout()} makes one read return 0 at once; with an empty queue a read waits for
 * its timeout. Output is collected; reads, writes, size queries and raw mode can be armed to
 * fail.
 */
final class FakeTerminal implements Terminal {

    @NotNull
    static final TerminalCapabilities CAPABILITIES = new TerminalCapabilities(ColorDepth.TRUE_COLOR);

    /** Identity marker: a read that takes it returns 0 without waiting. */
    @NotNull
    private static final byte[] TIMEOUT = new byte[0];

    @NotNull
    private final LinkedBlockingQueue<byte[]> inputs = new LinkedBlockingQueue<>();
    @NotNull
    private final List<Duration> readTimeouts = new CopyOnWriteArrayList<>();
    @NotNull
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();
    @NotNull
    private final AtomicReference<TerminalSize> size;
    @NotNull
    private final AtomicInteger writeCalls = new AtomicInteger();
    @NotNull
    private final AtomicInteger sizeQueries = new AtomicInteger();
    @NotNull
    private final AtomicInteger rawCloseCount = new AtomicInteger();
    @NotNull
    private final AtomicInteger rawOpenCount = new AtomicInteger();
    @NotNull
    private final Channel channel = new Channel();

    private volatile boolean closed;
    @Nullable
    private volatile Runnable closeAction;
    private volatile boolean closeOnSizeQuery;
    @NotNull
    private final Map<Integer, IOException> writeFailures = new ConcurrentHashMap<>();
    @Nullable
    private volatile CountDownLatch writeGate;
    @Nullable
    private volatile CountDownLatch writeEntered;
    @Nullable
    private volatile RuntimeException rawCloseFailure;
    @Nullable
    private volatile RuntimeException sizeFailure;
    @Nullable
    private volatile Exception rawModeFailure;
    @Nullable
    private volatile IOException readFailure;
    @Nullable
    private byte[] remainder;
    private int writeCount;

    FakeTerminal(@NotNull final TerminalSize initialSize) {
        this.size = new AtomicReference<>(initialSize);
    }

    void queueInput(@NotNull final byte... bytes) {
        if (bytes.length == 0) {
            throw new IllegalArgumentException("use queueEndOfInput()");
        }
        this.inputs.add(bytes.clone());
    }

    void queueTimeout() {
        this.inputs.add(TIMEOUT);
    }

    void queueEndOfInput() {
        this.inputs.add(new byte[0]);
    }

    void setSize(@NotNull final TerminalSize newSize) {
        this.size.set(newSize);
    }

    void failRead(@NotNull final IOException failure) {
        this.readFailure = failure;
    }

    /** The {@code number}-th write from now on (1 = the next one) throws {@code failure}. */
    void failWrite(@Range(from = 1, to = Integer.MAX_VALUE) final int number, @NotNull final IOException failure) {
        this.writeFailures.put(this.writeCalls.get() + number, failure);
    }

    /**
     * Makes the next write block until {@code release} is counted down; the returned latch is
     * released when that write has started blocking.
     */
    @NotNull
    CountDownLatch blockNextWrite(@NotNull final CountDownLatch release) {
        final CountDownLatch entered = new CountDownLatch(1);
        this.writeEntered = entered;
        this.writeGate = release;
        return entered;
    }

    void failRawClose(@NotNull final RuntimeException failure) {
        this.rawCloseFailure = failure;
    }

    // Closes the terminal at the start of the next size query, as if another thread closed it
    // between the reader's read and its size query.
    void closeOnNextSizeQuery() {
        this.closeOnSizeQuery = true;
    }

    void failSize(@NotNull final RuntimeException failure) {
        this.sizeFailure = failure;
    }

    void failRawMode(@NotNull final Exception failure) {
        this.rawModeFailure = failure;
    }

    @NotNull
    byte[] output() {
        synchronized (this.output) {
            return this.output.toByteArray();
        }
    }

    @Range(from = 0, to = Integer.MAX_VALUE)
    int writeCount() {
        synchronized (this.output) {
            return this.writeCount;
        }
    }

    @Range(from = 0, to = Integer.MAX_VALUE)
    int sizeQueries() {
        return this.sizeQueries.get();
    }

    @Range(from = 0, to = Integer.MAX_VALUE)
    int rawCloseCount() {
        return this.rawCloseCount.get();
    }

    @Range(from = 0, to = Integer.MAX_VALUE)
    int rawOpenCount() {
        return this.rawOpenCount.get();
    }

    @NotNull
    @Unmodifiable
    List<Duration> readTimeouts() {
        return List.copyOf(this.readTimeouts);
    }

    @Override
    @NotNull
    public TerminalSize size() throws IOException {
        this.sizeQueries.incrementAndGet();
        if (this.closeOnSizeQuery) {
            this.closeOnSizeQuery = false;
            close();
        }
        if (this.closed) {
            throw new IllegalStateException("terminal is closed");
        }
        final RuntimeException failure = this.sizeFailure;
        if (failure != null) {
            throw failure;
        }
        return this.size.get();
    }

    @Override
    @NotNull
    public TerminalCapabilities capabilities() {
        return CAPABILITIES;
    }

    @Override
    @NotNull
    public RawModeHandle enterRawMode() throws IOException {
        final Exception failure = this.rawModeFailure;
        if (failure instanceof IOException io) {
            throw io;
        }
        if (failure instanceof RuntimeException runtime) {
            throw runtime;
        }
        this.rawOpenCount.incrementAndGet();
        return new RawModeHandle() {
            @Override
            public void beforeTerminalClose(@NotNull final Runnable action) {
                Objects.requireNonNull(action, "action");
                FakeTerminal.this.closeAction = action;
            }

            @Override
            public void close() {
                FakeTerminal.this.closeAction = null;
                FakeTerminal.this.rawCloseCount.incrementAndGet();
                final RuntimeException closeFailure = FakeTerminal.this.rawCloseFailure;
                if (closeFailure != null) {
                    throw closeFailure;
                }
            }
        };
    }

    @Override
    @NotNull
    public RawByteChannel channel() {
        return this.channel;
    }

    // Like the real terminals: the action of an open raw mode handle runs while the channel is
    // still open, then the channel closes.
    @Override
    public void close() {
        final Runnable action = this.closeAction;
        this.closeAction = null;
        if (action != null && !this.closed) {
            action.run();
        }
        this.closed = true;
    }

    @SuppressWarnings("ReferenceEquality")
    private final class Channel implements RawByteChannel {

        @Override
        @Blocking
        @Range(from = -1, to = Integer.MAX_VALUE)
        public int read(
                @NotNull final byte[] buffer,
                @Range(from = 0, to = Integer.MAX_VALUE) final int offset,
                @Range(from = 0, to = Integer.MAX_VALUE) final int length,
                @NotNull final Duration timeout) throws IOException {
            Objects.requireNonNull(buffer, "buffer");
            Objects.checkFromIndexSize(offset, length, buffer.length);
            readTimeouts.add(timeout);
            final IOException failure = readFailure;
            if (failure != null) {
                throw failure;
            }
            if (closed) {
                return -1;
            }
            if (length == 0) {
                return 0;
            }
            byte[] chunk = remainder;
            remainder = null;
            if (chunk == null) {
                try {
                    chunk = inputs.poll(timeout.toNanos(), TimeUnit.NANOSECONDS);
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return 0;
                }
                if (chunk == null || chunk == TIMEOUT) {
                    return 0;
                }
                if (chunk.length == 0) {
                    inputs.add(chunk);
                    return -1;
                }
            }
            final int n = Math.min(length, chunk.length);
            System.arraycopy(chunk, 0, buffer, offset, n);
            if (n < chunk.length) {
                final byte[] rest = new byte[chunk.length - n];
                System.arraycopy(chunk, n, rest, 0, rest.length);
                remainder = rest;
            }
            return n;
        }

        @Override
        @Blocking
        public void write(@NotNull final byte[] buffer, @Range(from = 0, to = Integer.MAX_VALUE) final int offset,
                          @Range(from = 0, to = Integer.MAX_VALUE) final int length) throws IOException {
            Objects.requireNonNull(buffer, "buffer");
            Objects.checkFromIndexSize(offset, length, buffer.length);
            if (closed) {
                throw new ClosedChannelException();
            }
            final int number = writeCalls.incrementAndGet();
            final CountDownLatch gate = writeGate;
            if (gate != null) {
                writeGate = null;
                writeEntered.countDown();
                try {
                    gate.await();
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
            final IOException failure = writeFailures.remove(number);
            // Counting and appending under one lock lets a test that sees the count also see the bytes.
            synchronized (output) {
                writeCount++;
                if (failure != null) {
                    throw failure;
                }
                output.write(buffer, offset, length);
            }
        }
    }
}

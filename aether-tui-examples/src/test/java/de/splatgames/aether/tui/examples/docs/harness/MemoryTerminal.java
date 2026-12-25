package de.splatgames.aether.tui.examples.docs.harness;

// @start region="harness-memory-terminal"
import de.splatgames.aether.tui.terminal.ColorDepth;
import de.splatgames.aether.tui.terminal.RawByteChannel;
import de.splatgames.aether.tui.terminal.RawModeHandle;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.terminal.TerminalCapabilities;
import de.splatgames.aether.tui.terminal.TerminalSize;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedChannelException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** A terminal in memory: a test types into it and reads what the program wrote. */
public final class MemoryTerminal implements Terminal, RawByteChannel {

    private static final byte[] END = new byte[0];

    private final LinkedBlockingQueue<byte[]> typed = new LinkedBlockingQueue<>();
    private final ByteArrayOutputStream written = new ByteArrayOutputStream();
    private ByteBuffer pending = ByteBuffer.allocate(0);
    private volatile TerminalSize size;
    private volatile boolean raw;
    private volatile boolean closed;

    public MemoryTerminal(int columns, int rows) {
        size = new TerminalSize(rows, columns);
    }

    /** Sends the bytes that a real terminal sends for these keys. */
    public void type(String keys) {
        if (!keys.isEmpty()) {
            typed.add(keys.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** Ends the input, as if the terminal window was closed. */
    public void endInput() {
        typed.add(END);
    }

    public void resize(int columns, int rows) {
        size = new TerminalSize(rows, columns);
    }

    /** Everything that was written so far, with all escape sequences. */
    public synchronized String written() {
        return written.toString(StandardCharsets.UTF_8);
    }

    public boolean isRaw() {
        return raw;
    }

    @Override
    public int read(byte[] buffer, int offset, int length, Duration timeout) {
        if (!pending.hasRemaining()) {
            byte[] next;
            try {
                next = typed.poll(timeout.toNanos(), TimeUnit.NANOSECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return 0;
            }
            if (next == null) {
                return 0;
            }
            if (next.length == 0) {
                typed.add(END);
                return -1;
            }
            pending = ByteBuffer.wrap(next);
        }
        int count = Math.min(length, pending.remaining());
        pending.get(buffer, offset, count);
        return count;
    }

    @Override
    public synchronized void write(byte[] buffer, int offset, int length)
            throws ClosedChannelException {
        if (closed) {
            throw new ClosedChannelException();
        }
        written.write(buffer, offset, length);
    }

    @Override
    public TerminalSize size() {
        return size;
    }

    @Override
    public TerminalCapabilities capabilities() {
        return new TerminalCapabilities(ColorDepth.TRUE_COLOR);
    }

    @Override
    public RawModeHandle enterRawMode() {
        raw = true;
        return () -> raw = false;
    }

    @Override
    public RawByteChannel channel() {
        return this;
    }

    @Override
    public void close() {
        closed = true;
    }
}
// @end

package de.splatgames.aether.tui.core;

import de.splatgames.aether.tui.input.InputDecoder;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NonBlocking;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.VisibleForTesting;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * The read cycle of the input thread: terminal bytes into the decoder, decoded events and size
 * changes out through callbacks.
 *
 * <p>A terminal read cannot be interrupted, so the cycle never waits longer than the poll
 * interval, and waits only until the decoder's escape timeout is due while a sequence is pending.
 * Because the thread wakes at least that often anyway, it also resolves escape timeouts - the
 * decoder is confined to this thread - and polls the terminal size, which keeps resize detection
 * independent of timers and signals. {@link #step()} is one cycle, separate from {@link #run()},
 * so that the cycle can be tested call by call without a thread.</p>
 *
 * <p>Confinement: everything except {@link #requestStop()} runs on the reader thread. The decoder
 * and the buffer are handed over before the thread starts and are never touched by another
 * thread. Bytes go to the decoder unchanged; this class does not interpret them.</p>
 *
 * @author Erik Pförtner
 * @see EventLoop
 * @since 0.1.0
 */
final class InputReader implements Runnable {

    /**
     * The most bytes taken from the terminal in one read; a longer burst of input is split across
     * cycles, which the decoder handles like any other split.
     */
    @VisibleForTesting
    static final int BUFFER_SIZE = 4096;

    /** The terminal read from and whose size is polled. */
    @NotNull
    private final Terminal terminal;

    /** Turns the bytes into events; confined to the reader thread. */
    @NotNull
    private final InputDecoder decoder;

    /** The longest wait of one read. */
    @NotNull
    private final Duration pollInterval;

    /** Receives each decoded event, in input order. */
    @NotNull
    private final Consumer<InputEvent> onEvent;

    /** Receives each size change, after the events decoded in the same cycle. */
    @NotNull
    private final Consumer<ResizeEvent> onResize;

    /** Called once when the terminal reports end of input; the reader then ends. */
    @NotNull
    private final Runnable onEndOfInput;

    /** Receives the failure that ends the reader, whether thrown by the terminal or a callback. */
    @NotNull
    private final Consumer<Throwable> onFailure;

    /** The read buffer, reused for every read; confined to the reader thread. */
    @NotNull
    private final byte[] buffer = new byte[BUFFER_SIZE];

    /** The size last reported or given on construction, which the next poll is compared with. */
    @NotNull
    private TerminalSize lastSize;

    /**
     * Whether the reader is to end after the current cycle; volatile because it is set from another
     * thread while the reader thread reads it.
     */
    private volatile boolean stopRequested;

    /**
     * Creates a reader; nothing is read until {@link #step()} or {@link #run()} is called.
     *
     * @param terminal     the terminal to read from; must not be {@code null}
     * @param decoder      the decoder to feed, confined to the reader from now on; must not be
     *                     {@code null}
     * @param pollInterval the longest wait of one read; must not be {@code null}
     * @param initialSize  the size the application already knows, so that it is not reported
     *                     again; must not be {@code null}
     * @param onEvent      receives each decoded event; must not be {@code null}
     * @param onResize     receives each size change; must not be {@code null}
     * @param onEndOfInput called when the terminal reports end of input; must not be {@code null}
     * @param onFailure    receives the failure that ends {@link #run()}; must not be {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    InputReader(@NotNull final Terminal terminal, @NotNull final InputDecoder decoder,
                @NotNull final Duration pollInterval, @NotNull final TerminalSize initialSize,
                @NotNull final Consumer<InputEvent> onEvent, @NotNull final Consumer<ResizeEvent> onResize,
                @NotNull final Runnable onEndOfInput, @NotNull final Consumer<Throwable> onFailure) {
        this.terminal = Objects.requireNonNull(terminal, "terminal");
        this.decoder = Objects.requireNonNull(decoder, "decoder");
        this.pollInterval = Objects.requireNonNull(pollInterval, "pollInterval");
        this.lastSize = Objects.requireNonNull(initialSize, "initialSize");
        this.onEvent = Objects.requireNonNull(onEvent, "onEvent");
        this.onResize = Objects.requireNonNull(onResize, "onResize");
        this.onEndOfInput = Objects.requireNonNull(onEndOfInput, "onEndOfInput");
        this.onFailure = Objects.requireNonNull(onFailure, "onFailure");
    }

    /**
     * Performs one read cycle. Returns {@code false} at end of input, without querying the size:
     * a closed terminal would throw there, and a pending partial sequence is meaningless then.
     *
     * <p>A cycle waits for input at most the poll interval, or less while the decoder's escape
     * timeout is due sooner. Read bytes are fed to the decoder; a read that returned nothing
     * resolves an escape timeout instead. The decoded events are passed on, then the size is
     * polled and passed on if it changed. A terminal closed between the read and the size query
     * counts as end of input.</p>
     *
     * @return {@code true} if the cycle completed; {@code false} at end of input
     * @throws IOException if the terminal read or the size query fails
     */
    @VisibleForTesting
    @Blocking
    boolean step() throws IOException {
        final Duration wait = this.decoder.timeUntilTimeout()
                .filter(remaining -> remaining.compareTo(this.pollInterval) < 0)
                .orElse(this.pollInterval);
        final int n = this.terminal.channel().read(this.buffer, 0, BUFFER_SIZE, wait);
        if (n < 0) {
            return false;
        }
        final List<InputEvent> events = n > 0 ? this.decoder.feed(this.buffer, 0, n) : this.decoder.checkTimeout();
        for (final InputEvent event : events) {
            this.onEvent.accept(event);
        }
        final TerminalSize current;
        try {
            current = limited(this.terminal.size());
        } catch (final IllegalStateException e) {
            // Terminal.size() throws this once the terminal is closed, which can happen between
            // the read and here. A closed channel confirms it with -1 even for an empty read, and
            // a closed terminal is the end of input, not a failure.
            if (this.terminal.channel().read(this.buffer, 0, 0, Duration.ZERO) < 0) {
                return false;
            }
            throw e;
        }
        if (!current.equals(this.lastSize)) {
            this.lastSize = current;
            this.onResize.accept(new ResizeEvent(current.columns(), current.rows()));
        }
        return true;
    }

    /**
     * Limits a size reported by the terminal to {@link EventLoop#MAX_COLUMNS} columns and
     * {@link EventLoop#MAX_ROWS} rows.
     *
     * <p>Every size the session uses passes through here, the initial one included, so that the
     * program's {@code ResizeEvent}, the comparison with the last size and the screen buffer all
     * see the same limited value.</p>
     *
     * @param size the size the terminal reported; must not be {@code null}
     * @return {@code size} itself if it is within the limits, otherwise the limited size
     */
    @Contract(pure = true)
    @NotNull
    static TerminalSize limited(@NotNull final TerminalSize size) {
        if (size.columns() <= EventLoop.MAX_COLUMNS && size.rows() <= EventLoop.MAX_ROWS) {
            return size;
        }
        return new TerminalSize(Math.min(size.rows(), EventLoop.MAX_ROWS),
                Math.min(size.columns(), EventLoop.MAX_COLUMNS));
    }

    /**
     * Asks the reader to end, from any thread.
     *
     * <p>A read in progress cannot be interrupted, so the reader ends once its current cycle is
     * complete; the read of that cycle waits at most the poll interval.</p>
     */
    @NonBlocking
    void requestStop() {
        this.stopRequested = true;
    }

    /**
     * Runs read cycles until a stop is requested, the terminal reports end of input or a cycle
     * fails.
     *
     * <p>End of input is reported through {@code onEndOfInput}. Any failure, including one thrown
     * by a callback, ends the reader and is passed to {@code onFailure}, because this is the top of
     * the reader thread.</p>
     */
    @Override
    @Blocking
    public void run() {
        try {
            while (!this.stopRequested) {
                if (!step()) {
                    this.onEndOfInput.run();
                    return;
                }
            }
        } catch (final Throwable t) {
            this.onFailure.accept(t);
        }
    }
}

package de.splatgames.aether.tui.core;

import de.splatgames.aether.tui.input.InputDecoder;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.render.AnsiWriter;
import de.splatgames.aether.tui.render.Diff;
import de.splatgames.aether.tui.render.Frame;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.RawModeHandle;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.UndeclaredThrowableException;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;

/**
 * Runs a {@link Program} on a terminal: one thread that owns the application state, a message
 * queue that every other thread feeds, rendering by frame difference, and a terminal that is
 * restored on every way out.
 *
 * <p>{@link #run(Program)} takes over the terminal for the duration of a session. It switches
 * input to raw mode, moves to the alternate screen, enables bracketed paste and hides the cursor.
 * It then calls the program's {@link Program#init() init}, delivers the initial terminal size and
 * draws the first frame, and from then on takes messages from its queue one at a time: decoded
 * key, mouse and paste input, size changes, timer ticks, results of background work and messages
 * posted with {@link #post(Msg)}. Every message goes to {@link Program#update(Msg)}, the returned
 * {@link Cmd} is executed immediately, and after a batch of messages the program is rendered once.
 * When the session ends, everything is undone in reverse order and {@code run} returns.</p>
 *
 * <h2>Lifecycle</h2>
 * <ul>
 *   <li>An event loop runs at most once. {@link #run(Program)} on a loop that has run, is running
 *       or has been closed throws {@link IllegalStateException}.</li>
 *   <li>The session ends normally when the program executes {@link Cmd#quit()}, when
 *       {@link #close()} is called, when the terminal reports end of input, or when the thread
 *       waiting in {@code run} is interrupted.</li>
 *   <li>The session ends with a failure when the program, one of its mapping functions or the
 *       terminal throws, or when background work throws an {@link Error}; {@code run} then throws
 *       that failure after the terminal has been restored. A failure wins over a normal end: one
 *       that arrives while the session is already stopping, or is still queued when it stops, is
 *       thrown from {@code run} as well, with any further failures attached as suppressed.</li>
 *   <li>The loop never opens or closes the {@link Terminal}; the caller owns it and should keep
 *       it open until {@code run} has returned. Closing the terminal instead of the loop resets
 *       the session modes while the terminal still accepts output, through
 *       {@link RawModeHandle#beforeTerminalClose(Runnable)}, and ends the session normally. A
 *       terminal that does not run that action ends the session with an exception instead.</li>
 * </ul>
 *
 * <h2>Session Modes</h2>
 * <p>While a session runs, the terminal is in raw mode, shows the alternate screen (the shell's
 * content reappears afterwards), sends pastes bracketed and hides its cursor unless the program
 * shows it. Mouse reporting is off until the program asks for it with
 * {@link Cmd#mouseMode(MouseMode)}. Ctrl+C does not stop the program: raw mode delivers it as the
 * key {@code KeyEvent.CharKey('c', Modifiers.CONTROL)}, and the program decides what it means.</p>
 *
 * <h2>Restore Guarantee</h2>
 * <p>When {@code run} returns or throws, the session modes have been reset, raw mode has been
 * left, the input and timer threads have ended and the shutdown hook the loop registered is
 * removed. If the JVM shuts down during a session, for example through {@link System#exit(int)},
 * that shutdown hook resets the session modes and the terminal module restores the input mode.
 * If the loop is just then inside a write that the terminal does not accept, for example over a
 * stalled connection, the hook keeps the JVM alive for up to five seconds until that write has
 * completed and the loop has reset the session modes; a terminal that accepts no output for that
 * long is left in the session modes. A JVM that is killed cannot restore anything.</p>
 *
 * <h2>Input, Resize and Timing</h2>
 * <p>Input is read by a dedicated thread that waits at most the {@linkplain Builder#pollInterval
 * poll interval} per read. Between reads it resolves a pending escape sequence after the
 * {@linkplain Builder#escapeTimeout escape timeout} - so a lone Escape press arrives after that
 * delay - and compares the terminal size with the last one it saw; a change is delivered as
 * {@code Msg.Input(ResizeEvent)} and repaints the whole screen. The poll interval therefore bounds
 * both how quickly a resize is noticed and how quickly a stopping session releases the
 * terminal.</p>
 * <p>A reported size is limited to {@link #MAX_COLUMNS} columns and {@link #MAX_ROWS} rows, so
 * that a terminal reporting an implausible size cannot exhaust the heap. The program sees the
 * limited size in every {@code ResizeEvent} and draws into a buffer of that size; the rest of
 * such a screen stays empty. A change of the reported size that the limit
 * hides is not delivered.</p>
 *
 * <h2>Rendering</h2>
 * <p>The loop keeps one {@link ScreenBuffer} of the latest terminal size. To render, it clears the
 * buffer, lets the program draw, compares the result with the frame the terminal shows and writes
 * only the difference in a single write. A frame that did not change writes nothing. At most 256
 * queued signals are handled before a frame is rendered, so a flood of messages cannot starve the
 * screen.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>{@link #post(Msg)} and {@link #close()} may be called from any thread;
 * {@link #run(Program)} from any one thread. Internally the loop uses these threads:</p>
 * <ul>
 *   <li>{@code aether-event-loop} (virtual) - the only thread that calls the {@link Program} and
 *       the mapping functions of commands, executes commands, renders and writes to the terminal
 *       during the session;</li>
 *   <li>{@code aether-input-reader} (platform, daemon) - reads and decodes input and polls the
 *       size; it only enqueues. It is a platform thread because a terminal read is a native call
 *       that would occupy a virtual thread's carrier for its whole wait;</li>
 *   <li>{@code aether-frame-scheduler} (virtual) - waits for timer deadlines; it only
 *       enqueues;</li>
 *   <li>{@code aether-command-worker} (virtual, one per {@link Cmd#run}) - runs the work with the
 *       loop's {@link AetherContext} bound; it only enqueues;</li>
 *   <li>{@code aether-terminal-restore} (platform, shutdown hook) - resets the session modes if
 *       the JVM exits during a session.</li>
 * </ul>
 * <p>The program therefore never sees two threads at once. The queue is unbounded.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * public final class Counter implements Program {
 *     sealed interface CounterMsg extends Msg {
 *         record Saved(Instant at) implements CounterMsg { }
 *         record SaveFailed(Exception cause) implements CounterMsg { }
 *     }
 *
 *     private int count;
 *     private String status = "";
 *
 *     @Override
 *     public Cmd update(Msg msg) {
 *         return switch (msg) {
 *             case Msg.Input(KeyEvent.CharKey(int codePoint, Modifiers modifiers))
 *                     when codePoint == '+' -> {
 *                 count++;
 *                 yield Cmd.none();
 *             }
 *             case Msg.Input(KeyEvent.CharKey(int codePoint, Modifiers modifiers))
 *                     when codePoint == 's' -> Cmd.run(
 *                     () -> Files.writeString(Path.of("count.txt"), Integer.toString(count)),
 *                     path -> new CounterMsg.Saved(Instant.now()),
 *                     CounterMsg.SaveFailed::new);
 *             case CounterMsg.Saved(Instant at) -> {
 *                 status = "saved at " + at;
 *                 yield Cmd.none();
 *             }
 *             case CounterMsg.SaveFailed(Exception cause) -> {
 *                 status = "save failed: " + cause.getMessage();
 *                 yield Cmd.none();
 *             }
 *             case Msg.Input(KeyEvent.CharKey(int codePoint, Modifiers modifiers))
 *                     when codePoint == 'q' || (codePoint == 'c' && modifiers.control()) -> Cmd.quit();
 *             default -> Cmd.none();
 *         };
 *     }
 *
 *     @Override
 *     public void render(ScreenBuffer screen) {
 *         Theme theme = AetherContext.current().theme();
 *         screen.putString(0, 0, "count: " + count, theme.baseStyle().withBold(true));
 *         screen.putString(0, 1, status, theme.baseStyle().withForeground(theme.success()));
 *     }
 *
 *     public static void main(String[] args) throws IOException {
 *         try (Terminal terminal = Terminal.open();
 *              EventLoop loop = EventLoop.builder(terminal).theme(Theme.light()).build()) {
 *             loop.run(new Counter());
 *         }
 *     }
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Program
 * @see Cmd
 * @see Msg
 * @see AetherContext
 * @since 0.1.0
 */
public final class EventLoop implements AutoCloseable {

    /**
     * The poll interval of a builder that is not configured otherwise: 100 milliseconds.
     *
     * <p>Short enough that a resize is repainted without a noticeable delay, long enough that an
     * idle session costs about ten cheap wake-ups per second.</p>
     */
    @NotNull
    public static final Duration DEFAULT_POLL_INTERVAL = Duration.ofMillis(100);

    /**
     * The longest poll interval a builder accepts: one second.
     *
     * <p>The poll interval bounds how long {@link #close()} and the end of a session wait for the
     * input thread, so it is capped.</p>
     */
    @NotNull
    public static final Duration MAX_POLL_INTERVAL = Duration.ofSeconds(1);

    /**
     * The most signals handled in one batch before the program is rendered.
     *
     * <p>Batching keeps a burst of messages from rendering once per message; the cap keeps a
     * producer that posts faster than the program handles messages from starving the screen.</p>
     */
    static final int MAX_SIGNALS_PER_FRAME = 256;

    /**
     * How long the shutdown hook waits for the loop's own teardown when the loop is inside a
     * terminal write: five seconds.
     *
     * <p>A virtual event loop thread does not keep the JVM alive once the shutdown hooks have
     * ended, so the hook waits for the teardown to write the reset; the bound keeps a terminal
     * that never reads again from holding up the shutdown forever.</p>
     */
    static final Duration SHUTDOWN_RESTORE_WAIT = Duration.ofSeconds(5);

    /**
     * The most columns a session renders: 2048.
     *
     * <p>A terminal that reports more is treated as having this many: the program's
     * {@code ResizeEvent} and its screen buffer carry the limited width. The value is far beyond
     * any real screen and keeps the cells of one frame in the tens of megabytes.</p>
     *
     * @since 0.1.1
     */
    public static final int MAX_COLUMNS = 2048;

    /**
     * The most rows a session renders: 2048.
     *
     * <p>A terminal that reports more is treated as having this many, like {@link #MAX_COLUMNS}
     * for the width.</p>
     *
     * @since 0.1.1
     */
    public static final int MAX_ROWS = 2048;

    /**
     * The lifecycle of a loop, moved forward with compare-and-set so that {@link #run(Program)} and
     * {@link #close()} agree on who wins when they race.
     *
     * <p>{@code CLOSED} is a loop closed before it ever ran; only the error message differs.</p>
     */
    private enum State {

        /** Built and not yet run or closed; the only state from which {@code run} proceeds. */
        NEW,

        /** {@code run} has claimed the loop; the session is starting, running or tearing down. */
        RUNNING,

        /** The session has ended and its teardown has finished. */
        DONE,

        /** Closed before {@code run} was ever called. */
        CLOSED
    }

    /**
     * One entry of the loop's queue: messages, input, timers, command results, failures and stop
     * requests, in the order the event loop thread handles them.
     *
     * <p>The hierarchy is sealed so that {@link #handle(Signal)} covers every kind without a
     * default branch.</p>
     */
    private sealed interface Signal permits Deliver, Resized, TickFired, RunCompleted, EndOfInput, Failure, Stop {
    }

    /**
     * A message for {@link Program#update(Msg)}: decoded input or a message posted with
     * {@link #post(Msg)}.
     *
     * @param msg the message to deliver; never {@code null}
     */
    private record Deliver(@NotNull Msg msg) implements Signal {
    }

    /**
     * A terminal size change noticed by the input thread.
     *
     * <p>It is separate from {@link Deliver} because the loop adopts the size for rendering
     * before the program sees it, so that any render later in the same batch already uses the
     * new size and paints in full; a {@code Msg.Input(ResizeEvent)} posted by the application
     * does not adopt a size by itself.</p>
     *
     * @param size the new size; never {@code null}
     */
    private record Resized(@NotNull ResizeEvent size) implements Signal {
    }

    /**
     * A timer whose deadline has passed.
     *
     * <p>The tick's message function is applied on the event loop thread, not on the scheduler
     * thread that measured the deadline, so that it runs on the same thread as
     * {@link Program#update(Msg)}.</p>
     *
     * @param tick the command that scheduled the timer; never {@code null}
     * @param at   the wall-clock time taken when the timer fired; never {@code null}
     */
    private record TickFired(@NotNull Cmd.Tick tick, @NotNull Instant at) implements Signal {
    }

    /**
     * The outcome of the work of a {@link Cmd#run} command, carried back to the event loop thread
     * so that the mapping functions run there.
     *
     * @param run     the command whose work completed; never {@code null}
     * @param value   the value the work returned, which may be {@code null}; meaningless when
     *                {@code failure} is set
     * @param failure the exception the work threw, or {@code null} if it completed normally
     */
    private record RunCompleted(@NotNull Cmd.Run<?> run, @Nullable Object value, @Nullable Exception failure)
            implements Signal {
    }

    /** The terminal reported end of input; the session ends normally. */
    private record EndOfInput() implements Signal {
    }

    /**
     * A failure of another thread that ends the session: the input reader, the frame scheduler or
     * an {@link Error} thrown by a command's work.
     *
     * @param cause the failure, thrown from {@code run} unless an earlier one wins; never
     *              {@code null}
     */
    private record Failure(@NotNull Throwable cause) implements Signal {
    }

    /**
     * Wakes the event loop thread from its wait on the queue after {@link #stopRequested} was set,
     * so that a stop request takes effect even while no other signal arrives.
     */
    private record Stop() implements Signal {
    }

    /**
     * One step of {@link #teardown}, which may throw anything, so that {@link #attempt} can run the
     * steps one after another and record every failure.
     */
    @FunctionalInterface
    private interface TeardownStep {

        /**
         * Performs the step.
         *
         * @throws Exception if the step fails; the failure is recorded and later steps still run
         */
        void run() throws Exception;
    }

    /** The terminal the session runs on; owned by the caller, never opened or closed here. */
    @NotNull
    private final Terminal terminal;

    /** The theme bound in the {@link AetherContext} of the session. */
    @NotNull
    private final Theme theme;

    /** How long the input decoder waits for the next byte of an escape sequence. */
    @NotNull
    private final Duration escapeTimeout;

    /**
     * The longest wait of one terminal read, and of the shutdown hook for the output lock before it
     * waits for the teardown instead.
     */
    @NotNull
    private final Duration pollInterval;

    /** The monotonic clock in nanoseconds, shared by the input decoder and the frame scheduler. */
    @NotNull
    private final LongSupplier nanoClock;

    /** The wall clock that stamps the instant a timer fired. */
    @NotNull
    private final InstantSource instantSource;

    /**
     * The lifecycle state; atomic because {@link #run(Program)}, {@link #close()} and
     * {@link #offer(Signal)} read and move it from different threads.
     */
    @NotNull
    private final AtomicReference<State> state = new AtomicReference<>(State.NEW);

    /**
     * The signals for the event loop thread; unbounded, fed from any thread and taken only by the
     * event loop thread.
     */
    @NotNull
    private final LinkedBlockingQueue<Signal> queue = new LinkedBlockingQueue<>();

    /**
     * Counted down once the session's teardown has finished, or when the event loop thread could
     * not be started; {@code run} and {@code close} wait on it.
     */
    @NotNull
    private final CountDownLatch finished = new CountDownLatch(1);

    /**
     * Serializes terminal writes of the event loop thread with the early reset of the shutdown hook
     * or of a terminal close, and guards the check of {@link #restoredEarly} against a concurrent
     * early reset.
     */
    @NotNull
    private final ReentrantLock outputLock = new ReentrantLock();

    /**
     * Whether the session modes are entered and not yet reset. Whoever moves it from {@code true}
     * to {@code false} - the teardown, the shutdown hook or a terminal close during the session -
     * writes the reset, so it is written once.
     */
    @NotNull
    private final AtomicBoolean sessionModesActive = new AtomicBoolean();

    /**
     * Set once the shutdown hook or a terminal close has reset the session modes before the
     * teardown, so that no later write reaches the terminal.
     */
    @NotNull
    private final AtomicBoolean restoredEarly = new AtomicBoolean();

    /**
     * The command worker threads that are still running; added by the event loop thread, removed
     * by each worker when it ends, and interrupted by the teardown.
     */
    @NotNull
    private final Set<Thread> workers = ConcurrentHashMap.newKeySet();

    /** Failures of the reader or scheduler that arrived after the stop request. */
    @NotNull
    private final Queue<Throwable> lateFailures = new ConcurrentLinkedQueue<>();

    /**
     * Whether the session is to end; only ever set to {@code true}, from any thread. Volatile
     * because it is written without a lock and read by every thread that offers a signal.
     */
    private volatile boolean stopRequested;

    /**
     * The event loop thread, assigned by {@code run} before that thread starts; {@code null} until
     * then. {@link #close()} compares it with the calling thread so that it never waits for itself.
     */
    @Nullable
    private volatile Thread loopThread;

    /**
     * The first failure of the session, with later ones attached as suppressed; {@code null} while
     * nothing failed. Written only by the event loop thread; read by {@code run} after
     * {@code finished}.
     */
    @Nullable
    private volatile Throwable failure;

    // Confined to the event loop thread; program is handed over before that thread starts.

    /**
     * The program of the session; {@code null} until {@code run} hands it over before starting the
     * event loop thread, which is from then on the only thread that uses it.
     */
    @Nullable
    private Program program;

    /**
     * The context bound while the program and its commands run; {@code null} until the session
     * has started. Confined to the event loop thread, which passes it to each command worker.
     */
    @Nullable
    private AetherContext context;

    /**
     * The timer queue of the session; {@code null} until the session creates it. Confined to the
     * event loop thread.
     */
    @Nullable
    private FrameScheduler scheduler;

    /**
     * The latest terminal size, which the render buffer follows; {@code null} until the initial
     * size is applied. Confined to the event loop thread.
     */
    @Nullable
    private ResizeEvent size;

    /**
     * The buffer the program draws into, reused while the size does not change; {@code null} until
     * the first render. Confined to the event loop thread.
     */
    @Nullable
    private ScreenBuffer buffer;

    /**
     * The frame the terminal currently shows, which the next render is compared with; {@code null}
     * when the next frame must be painted in full. Confined to the event loop thread.
     */
    @Nullable
    private Frame shown;

    /**
     * The mouse reporting mode the terminal is in, so that a command asking for the current mode
     * writes nothing. Confined to the event loop thread.
     */
    @NotNull
    private MouseMode mouseMode = MouseMode.OFF;

    /**
     * Creates a loop with the builder's current settings; only {@link Builder#build()} calls it.
     *
     * <p>The settings are copied, so a later change to the builder does not affect this loop. The
     * builder has already validated every value.</p>
     *
     * @param builder the builder to copy the settings from; must not be {@code null}
     */
    private EventLoop(@NotNull final Builder builder) {
        this.terminal = builder.terminal;
        this.theme = builder.theme;
        this.escapeTimeout = builder.escapeTimeout;
        this.pollInterval = builder.pollInterval;
        this.nanoClock = builder.nanoClock;
        this.instantSource = builder.instantSource;
    }

    /**
     * Returns a builder for an event loop on the given terminal.
     *
     * <p>The terminal is not touched until {@link #run(Program)}.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * EventLoop loop = EventLoop.builder(terminal)
     *         .theme(Theme.light())
     *         .escapeTimeout(Duration.ofMillis(25))
     *         .build();
     * }</pre>
     *
     * @param terminal the terminal the loop will run on; must not be {@code null}; it stays owned
     *                 by the caller
     * @return a new builder with default settings; never {@code null}
     * @throws NullPointerException if {@code terminal} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    public static Builder builder(@NotNull final Terminal terminal) {
        return new Builder(terminal);
    }

    /**
     * Runs a session with the given program and returns when it has ended and the terminal is
     * restored.
     *
     * <p>The session runs on a new virtual thread named {@code aether-event-loop}; the calling
     * thread waits. The steps are: enter raw mode, register a shutdown hook, enter the session
     * modes, read the terminal size, start the input and timer threads, execute
     * {@link Program#init()}, deliver {@code Msg.Input(ResizeEvent)} of the initial size, render the
     * first frame in full, then handle messages until the session ends. Messages posted before this
     * call are delivered after the initial size.</p>
     *
     * <p>If the calling thread is interrupted while waiting - or its interrupt status is already
     * set on entry - the session is stopped as by {@link #close()}. The call still waits until the
     * terminal is restored, then returns (or throws a failure) with the interrupt status set.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * try (Terminal terminal = Terminal.open();
     *      EventLoop loop = EventLoop.builder(terminal).build()) {
     *     loop.run(new Counter());
     * } catch (IOException e) {
     *     System.err.println("terminal failure: " + e.getMessage());
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>The first failure of the session is thrown as the same instance that occurred. Failures
     * while restoring the terminal afterwards are attached to it as
     * {@linkplain Throwable#getSuppressed() suppressed} exceptions; if the session itself did not
     * fail, the first restore failure is thrown with later ones suppressed on it. If raw mode
     * cannot be entered, nothing is written to the terminal.</p>
     *
     * @param program the program to run; must not be {@code null}
     * @throws NullPointerException  if {@code program} is {@code null}
     * @throws IllegalStateException if this loop has already run, is running or was closed; or as
     *                               a session failure, for example when a raw mode handle of the
     *                               terminal is already open or the terminal was closed
     * @throws IOException           if terminal I/O fails, including
     *                               {@link java.nio.channels.ClosedChannelException} when the
     *                               terminal was closed during the session and does not support
     *                               {@link RawModeHandle#beforeTerminalClose(Runnable)}
     * @throws RuntimeException      if the program, a mapping function of a command, or the terminal
     *                               throws it, or a {@link NullPointerException} if the program
     *                               returns a {@code null} command
     * @throws Error                 if the program, a command's work or the terminal throws it
     */
    @Blocking
    public void run(@NotNull final Program program) throws IOException {
        Objects.requireNonNull(program, "program");
        if (!this.state.compareAndSet(State.NEW, State.RUNNING)) {
            throw new IllegalStateException(
                    this.state.get() == State.CLOSED ? "event loop is closed" : "an EventLoop runs only once");
        }
        this.program = program;
        final Thread thread = Thread.ofVirtual().name("aether-event-loop").unstarted(this::session);
        this.loopThread = thread;
        try {
            thread.start();
        } catch (final Throwable t) {
            this.state.set(State.DONE);
            this.finished.countDown();
            throw t;
        }
        boolean interrupted = false;
        while (true) {
            try {
                this.finished.await();
                break;
            } catch (final InterruptedException e) {
                interrupted = true;
                requestStop();
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
        final Throwable thrown = this.failure;
        if (thrown == null) {
            return;
        }
        if (thrown instanceof IOException io) {
            throw io;
        }
        if (thrown instanceof RuntimeException runtime) {
            throw runtime;
        }
        if (thrown instanceof Error error) {
            throw error;
        }
        throw new UndeclaredThrowableException(thrown);
    }

    /**
     * Queues a message for {@link Program#update(Msg)}.
     *
     * <p>May be called from any thread, including the event loop thread itself and before
     * {@link #run(Program)}. Messages from one thread are delivered in the order they were posted.
     * A message posted from inside {@code update} is handled in a later call, not re-entrantly.
     * Messages posted before {@code run} are delivered after the initial size.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * record LogLine(String text) implements Msg { }
     *
     * Thread.ofVirtual().start(() -> {
     *     for (String line : tail(logFile)) {
     *         if (!loop.post(new LogLine(line))) {
     *             return;   // the session has ended
     *         }
     *     }
     * });
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>A message queued at the moment the session stops may be discarded although this method
     * returned {@code true}; after the stop is visible, it returns {@code false}.</p>
     *
     * <h4>Performance Notes</h4>
     * <p>The queue is unbounded; a producer that posts faster than the program handles messages
     * grows memory. At most 256 messages are handled per rendered frame.</p>
     *
     * @param msg the message; must not be {@code null}
     * @return {@code true} if the message was queued; {@code false} if the loop is stopping, has
     *         ended or was closed, in which case the message is dropped
     * @throws NullPointerException if {@code msg} is {@code null}, in every state
     */
    public boolean post(@NotNull final Msg msg) {
        Objects.requireNonNull(msg, "msg");
        return offer(new Deliver(msg));
    }

    /**
     * Stops the session, if one runs, and waits until the terminal is restored.
     *
     * <ul>
     *   <li>Before {@link #run(Program)}: the loop can no longer run; a later {@code run} throws
     *       {@link IllegalStateException}.</li>
     *   <li>While running, called from any thread other than the event loop thread: requests the
     *       stop and waits, without reacting to interruption, until {@code run}'s teardown has
     *       finished; an interrupt received meanwhile is re-asserted before returning.</li>
     *   <li>While running, called on the event loop thread (for example from
     *       {@link Program#update(Msg)}): only requests the stop and returns; the session ends
     *       after the current message.</li>
     *   <li>After the session has ended: does nothing.</li>
     * </ul>
     * <p>A failure of the session is never thrown here; {@code run} throws it. Work started with
     * {@link Cmd#run} may call this method: the teardown does not wait for work threads.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Thread.ofVirtual().start(() -> {
     *     awaitShutdownRequest();
     *     loop.close();   // run(...) returns normally on its own thread
     * });
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>Do not call this method from a JVM shutdown hook while the event loop thread is itself
     * inside {@link System#exit(int)}: the loop cannot finish then, and the call waits forever.
     * The loop's own shutdown hook already restores the terminal.</p>
     */
    @Override
    @Blocking
    public void close() {
        if (this.state.compareAndSet(State.NEW, State.CLOSED)) {
            return;
        }
        if (this.state.get() != State.RUNNING) {
            return;
        }
        requestStop();
        if (Thread.currentThread() != this.loopThread) {
            awaitFinishedUninterruptibly();
        }
    }

    /**
     * Resets the session modes on behalf of the shutdown hook and stops the session, waiting at
     * most {@link #SHUTDOWN_RESTORE_WAIT} for a write in flight.
     *
     * <p>The registered hook calls it through {@link #restoreFromShutdownHook()}; it is
     * package-private so that tests can drive the hook's restore without shutting the JVM down.</p>
     *
     * @throws IOException if writing the reset sequence to the terminal fails; the session modes
     *                     count as reset nevertheless, so no later write reaches the terminal
     */
    @VisibleForTesting
    @Blocking
    void restoreForShutdown() throws IOException {
        restoreForShutdown(SHUTDOWN_RESTORE_WAIT);
    }

    /**
     * Resets the session modes on behalf of the shutdown hook and stops the session.
     *
     * <p>Requests that the loop stop, then waits up to one poll interval for the output lock. With
     * the lock, it writes {@code leaveSession()} unless the teardown already has, and from then on
     * every {@link #write(byte[])} of the loop is a no-op, so no later output can switch a mode on
     * again. Without the lock, the event loop thread is inside a write that the terminal does not
     * accept at the moment. The reset is then left to the loop's own teardown, which writes it as
     * soon as that write has completed, and this call waits up to {@code teardownWait} for the
     * teardown to finish: the event loop thread is virtual and does not keep the JVM alive once
     * the shutdown hooks have returned. Either way the reset is written exactly once, shared with
     * the teardown through {@link #sessionModesActive}. Raw mode itself is restored by the
     * terminal module's own hook.</p>
     *
     * <p>If the calling thread is interrupted while it waits, it stops waiting, the reset is left
     * to the teardown and the interrupt status is set again.</p>
     *
     * @param teardownWait how long to wait for the teardown when the loop is inside a write;
     *                     must not be {@code null}
     * @throws IOException if writing the reset sequence to the terminal fails; the session modes
     *                     count as reset nevertheless, so no later write reaches the terminal
     */
    @VisibleForTesting
    @Blocking
    void restoreForShutdown(@NotNull final Duration teardownWait) throws IOException {
        if (!this.sessionModesActive.get()) {
            return;
        }
        requestStop();
        final boolean locked;
        try {
            locked = this.outputLock.tryLock(this.pollInterval.toNanos(), TimeUnit.NANOSECONDS);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        if (!locked) {
            awaitTeardown(teardownWait);
            return;
        }
        try {
            leaveSessionEarly();
        } finally {
            this.outputLock.unlock();
        }
    }

    /**
     * Writes {@code leaveSession()} ahead of the teardown, unless it has already been written, and
     * makes every later {@link #write(byte[])} a no-op. The caller holds {@link #outputLock}.
     *
     * @throws IOException if writing the reset sequence fails; the session modes count as reset
     *                     nevertheless
     */
    @Blocking
    private void leaveSessionEarly() throws IOException {
        if (!this.sessionModesActive.compareAndSet(true, false)) {
            return;
        }
        this.restoredEarly.set(true);
        final byte[] bytes = TerminalModes.leaveSession();
        this.terminal.channel().write(bytes, 0, bytes.length);
    }

    /**
     * Resets the session modes and stops the session when the terminal is closed during it; the
     * action set with {@link RawModeHandle#beforeTerminalClose(Runnable)}.
     *
     * <p>{@code Terminal.close()} runs it on its own thread while the channel still accepts
     * writes, so the reset reaches the terminal before the channel refuses output. It waits for a
     * write in flight at most {@link #SHUTDOWN_RESTORE_WAIT}; if that runs out, the teardown's
     * write of the reset fails on the closed channel. A failure of the write is kept in
     * {@link #lateFailures}, so that {@code run} throws it.</p>
     */
    @Blocking
    private void restoreBeforeTerminalClose() {
        if (!this.sessionModesActive.get()) {
            return;
        }
        requestStop();
        final boolean locked;
        try {
            locked = this.outputLock.tryLock(SHUTDOWN_RESTORE_WAIT.toNanos(), TimeUnit.NANOSECONDS);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        if (!locked) {
            return;
        }
        try {
            leaveSessionEarly();
        } catch (final IOException e) {
            this.lateFailures.add(e);
        } finally {
            this.outputLock.unlock();
        }
    }

    /**
     * Waits a bounded time for the session's teardown to finish, on behalf of the shutdown hook.
     *
     * <p>An interrupt ends the wait early and is set again, because a shutdown hook has no caller
     * that could handle it.</p>
     *
     * @param wait the longest wait; must not be {@code null}
     * @return {@code true} if the teardown finished in time; {@code false} if the wait ran out or
     *         was interrupted, in which case the JVM may end before the reset is written
     */
    @Blocking
    private boolean awaitTeardown(@NotNull final Duration wait) {
        try {
            return this.finished.await(wait.toNanos(), TimeUnit.NANOSECONDS);
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * The body of the {@code aether-terminal-restore} shutdown hook.
     *
     * <p>A shutdown hook is a {@link Runnable} and cannot throw a checked exception, so a write
     * failure is rethrown unchecked; it is not swallowed, because the hook thread's
     * uncaught-exception handler reports it.</p>
     *
     * @throws UncheckedIOException if resetting the session modes fails, wrapping the
     *                              {@link IOException}
     */
    @Blocking
    private void restoreFromShutdownHook() {
        try {
            restoreForShutdown();
        } catch (final IOException e) {
            // Rethrown so the hook thread's uncaught-exception handler reports it.
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Queues a signal for the event loop thread unless the session is stopping, has ended or was
     * closed.
     *
     * <p>Every producer - {@link #post(Msg)}, the input reader, the frame scheduler and the command
     * workers - goes through here, so that nothing new is queued once a stop is visible. The check
     * and the enqueue are not atomic: a signal queued at the moment the session stops may still be
     * discarded by the teardown, which keeps only failures.</p>
     *
     * @param signal the signal to queue; must not be {@code null}
     * @return {@code true} if the signal was queued; {@code false} if it was dropped
     */
    private boolean offer(@NotNull final Signal signal) {
        final State current = this.state.get();
        if (this.stopRequested || current == State.DONE || current == State.CLOSED) {
            return false;
        }
        this.queue.add(signal);
        return true;
    }

    /**
     * Asks the session to end, from any thread; the event loop thread ends after the signal it is
     * handling.
     *
     * <p>The flag makes every producer's {@link #offer(Signal)} refuse from now on, and the
     * {@link Stop} signal - queued past that check - wakes the event loop thread if it is waiting
     * on an empty queue. Calling it again has no further effect beyond another wake-up signal.</p>
     */
    private void requestStop() {
        this.stopRequested = true;
        this.queue.add(new Stop());
    }

    /**
     * Reports a failure of the input reader or the frame scheduler.
     *
     * <p>A failure that can no longer be queued because the session is already stopping is kept in
     * {@link #lateFailures}, so that the teardown still attaches it and no failure is lost.</p>
     *
     * @param cause the failure; must not be {@code null}
     */
    private void reportFailure(@NotNull final Throwable cause) {
        if (!offer(new Failure(cause))) {
            this.lateFailures.add(cause);
        }
    }

    /**
     * Waits until the session's teardown has finished, without giving up on interruption.
     *
     * <p>{@link #close()} promises that the terminal is restored when it returns, so an interrupt
     * cannot cut the wait short; it is remembered and the interrupt status is set again before
     * returning.</p>
     */
    @Blocking
    private void awaitFinishedUninterruptibly() {
        boolean interrupted = false;
        while (true) {
            try {
                this.finished.await();
                break;
            } catch (final InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * The body of the event loop thread: sets up the session, runs the loop inside the bound
     * {@link AetherContext} and always tears down.
     *
     * <p>Each resource is remembered only once it has been acquired and the teardown releases only
     * what is remembered, so a failure half way through the set-up undoes exactly what was done.
     * Every failure is recorded for {@code run} rather than thrown, because this is the top of the
     * thread. If a stop was requested before the thread started, the terminal is never touched.</p>
     */
    @Blocking
    private void session() {
        RawModeHandle raw = null;
        Thread hook = null;
        InputReader reader = null;
        Thread readerThread = null;
        try {
            if (this.stopRequested) {
                return;
            }
            this.context = new AetherContext(this.terminal.capabilities(), this.theme);
            raw = this.terminal.enterRawMode();
            raw.beforeTerminalClose(this::restoreBeforeTerminalClose);
            final Thread restore = Thread.ofPlatform().name("aether-terminal-restore")
                    .unstarted(this::restoreFromShutdownHook);
            Runtime.getRuntime().addShutdownHook(restore);
            hook = restore;
            this.sessionModesActive.set(true);
            write(TerminalModes.enterSession());
            this.mouseMode = MouseMode.OFF;
            final TerminalSize initial = InputReader.limited(this.terminal.size());
            reader = new InputReader(this.terminal, new InputDecoder(this.escapeTimeout, this.nanoClock),
                    this.pollInterval, initial,
                    event -> offer(new Deliver(new Msg.Input(event))),
                    resized -> offer(new Resized(resized)),
                    () -> offer(new EndOfInput()),
                    this::reportFailure);
            this.scheduler = new FrameScheduler(this.nanoClock, this.instantSource,
                    (tick, at) -> offer(new TickFired(tick, at)),
                    this::reportFailure);
            this.scheduler.start();
            readerThread = Thread.ofPlatform().daemon(true).name("aether-input-reader").unstarted(reader);
            readerThread.start();
            final ResizeEvent initialSize = new ResizeEvent(initial.columns(), initial.rows());
            this.context.<Void, IOException>call(() -> {
                loop(initialSize);
                return null;
            });
        } catch (final Throwable t) {
            addFailure(t);
        } finally {
            teardown(raw, hook, reader, readerThread);
        }
    }

    /**
     * Calls {@link Program#init()}, delivers the initial size, renders the first frame and then
     * handles signals in batches until a stop is requested; a stop requested in between skips the
     * remaining steps.
     *
     * <p>A batch is one blocking take followed by at most {@link #MAX_SIGNALS_PER_FRAME} minus one
     * signals that are already queued; the program is rendered once after a batch in which
     * {@code update} was called and no stop was requested. An interrupt of the event loop thread
     * while it waits requests a stop.</p>
     *
     * @param initialSize the terminal size read during set-up; must not be {@code null}
     * @throws IOException if writing to the terminal fails
     */
    @Blocking
    private void loop(@NotNull final ResizeEvent initialSize) throws IOException {
        dispatchCmd(requireMessageResult(this.program.init(), "init returned null"));
        if (this.stopRequested) {
            return;
        }
        applyResize(initialSize);
        update(new Msg.Input(initialSize));
        if (this.stopRequested) {
            return;
        }
        render();
        while (!this.stopRequested) {
            final Signal first;
            try {
                first = this.queue.take();
            } catch (final InterruptedException e) {
                requestStop();
                return;
            }
            boolean updated = handle(first);
            for (int handled = 1; handled < MAX_SIGNALS_PER_FRAME && !this.stopRequested; handled++) {
                final Signal next = this.queue.poll();
                if (next == null) {
                    break;
                }
                updated |= handle(next);
            }
            if (updated && !this.stopRequested) {
                render();
            }
        }
    }

    /**
     * Handles one signal on the event loop thread.
     *
     * <p>Mapping functions of commands - a tick's message function and a run command's success or
     * failure mapping - are applied here rather than on the thread that produced the signal, so
     * that they run on the same thread as {@link Program#update(Msg)}. The work of a
     * {@link Cmd#run} command itself runs on its own worker thread, not here. A failure signal is
     * recorded and ends the session; it never reaches the program.</p>
     *
     * @param signal the signal to handle; must not be {@code null}
     * @return whether {@code update} was called, which decides whether the batch is rendered
     * @throws IOException          if a command writes to the terminal and the write fails
     * @throws NullPointerException if the program or a mapping function returns {@code null}
     */
    @Blocking
    private boolean handle(@NotNull final Signal signal) throws IOException {
        return switch (signal) {
            case Deliver(Msg msg) -> {
                update(msg);
                yield true;
            }
            case Resized(ResizeEvent resized) -> {
                applyResize(resized);
                update(new Msg.Input(resized));
                yield true;
            }
            case TickFired(Cmd.Tick tick, Instant at) -> {
                update(requireMessageResult(tick.message().apply(at), "tick message returned null"));
                yield true;
            }
            case RunCompleted(Cmd.Run<?> run, Object value, Exception thrown) -> {
                update(thrown == null
                        ? mapSuccess(run, value)
                        : requireMessageResult(run.onFailure().apply(thrown), "onFailure returned null"));
                yield true;
            }
            case EndOfInput() -> {
                requestStop();
                yield false;
            }
            case Failure(Throwable cause) -> {
                addFailure(cause);
                requestStop();
                yield false;
            }
            case Stop() -> false;
        };
    }

    /**
     * Applies a run command's success mapping to the value its work returned.
     *
     * <p>It is a separate generic method because the signal carries the command as
     * {@code Cmd.Run<?>}; capturing the wildcard as {@code T} is what allows the unchecked cast of
     * the value to the type the mapping accepts.</p>
     *
     * @param <T>   the result type of the command's work
     * @param run   the command whose work completed; must not be {@code null}
     * @param value the value its work returned; may be {@code null}
     * @return the message the mapping returned; never {@code null}
     * @throws NullPointerException if the mapping returns {@code null}
     */
    @SuppressWarnings("unchecked")
    @NotNull
    private static <T> Msg mapSuccess(@NotNull final Cmd.Run<T> run, @Nullable final Object value) {
        // The value was produced by this run's own work, so it has the run's type.
        return requireMessageResult(run.onSuccess().apply((T) value), "onSuccess returned null");
    }

    /**
     * Returns a result of application code, rejecting {@code null}.
     *
     * <p>The exception message names the function that returned {@code null}, so that a program
     * author sees which of their functions broke the contract.</p>
     *
     * @param <R>     the type of the result
     * @param result  the value returned by the program or a mapping function; may be {@code null}
     * @param message the message of the exception if {@code result} is {@code null}; must not be
     *                {@code null}
     * @return {@code result}, which is not {@code null}
     * @throws NullPointerException with {@code message} if {@code result} is {@code null}
     */
    @Contract(value = "null, _ -> fail; !null, _ -> param1", pure = true)
    @NotNull
    private static <R> R requireMessageResult(@Nullable final R result, @NotNull final String message) {
        if (result == null) {
            throw new NullPointerException(message);
        }
        return result;
    }

    /**
     * Delivers one message to {@link Program#update(Msg)} and executes the command it returns.
     *
     * @param msg the message; must not be {@code null}
     * @throws IOException          if the command writes to the terminal and the write fails
     * @throws NullPointerException if {@code update} returns {@code null}
     */
    @Blocking
    private void update(@NotNull final Msg msg) throws IOException {
        dispatchCmd(requireMessageResult(this.program.update(msg), "update returned null"));
    }

    /**
     * Executes a command on the event loop thread.
     *
     * <p>Nothing is executed once a stop has been requested, which is how {@link Cmd#quit()} skips
     * the rest of a batch. A mouse mode is written only when it differs from the current one.</p>
     *
     * @param cmd the command; must not be {@code null}
     * @throws IOException if writing a mouse mode change to the terminal fails
     */
    @Blocking
    private void dispatchCmd(@NotNull final Cmd cmd) throws IOException {
        if (this.stopRequested) {
            return;
        }
        switch (cmd) {
            case Cmd.None _ -> {
            }
            case Cmd.Batch(List<Cmd> commands) -> {
                for (final Cmd command : commands) {
                    dispatchCmd(command);
                }
            }
            case Cmd.Run<?> run -> startWorker(run);
            case Cmd.Tick tick -> this.scheduler.schedule(tick);
            case Cmd.Quit _ -> requestStop();
            case Cmd.SetMouseMode(MouseMode mode) -> {
                if (mode != this.mouseMode) {
                    write(TerminalModes.mouse(mode));
                    this.mouseMode = mode;
                }
            }
        }
    }

    /**
     * Starts the work of a run command on a new virtual thread named {@code aether-command-worker}.
     *
     * <p>The context is read here, on the event loop thread that confines it, and handed to the
     * worker. The thread is registered before it starts, so that the teardown can interrupt it.</p>
     *
     * @param run the command whose work to start; must not be {@code null}
     */
    private void startWorker(@NotNull final Cmd.Run<?> run) {
        final AetherContext bound = this.context;
        final Thread worker = Thread.ofVirtual().name("aether-command-worker").unstarted(() -> work(run, bound));
        this.workers.add(worker);
        worker.start();
    }

    /**
     * The body of a command worker thread: runs the work with the context bound and queues its
     * outcome.
     *
     * <p>An {@link Exception} is an expected outcome that the command's failure mapping handles; an
     * {@link Error} ends the session. An error that can no longer be queued is rethrown instead,
     * because this is the top of the thread and the failure must not be dropped.</p>
     *
     * @param run   the command whose work to run; must not be {@code null}
     * @param bound the context of the session; must not be {@code null}
     * @throws Error if the work throws one after the session has stopped
     */
    @Blocking
    private void work(@NotNull final Cmd.Run<?> run, @NotNull final AetherContext bound) {
        try {
            // Scoped value bindings are not inherited by a plain new thread, so bind again here.
            final Object value = bound.<Object, Exception>call(run.work()::call);
            offer(new RunCompleted(run, value, null));
        } catch (final Exception e) {
            offer(new RunCompleted(run, null, e));
        } catch (final Error e) {
            if (!offer(new Failure(e))) {
                // The session is over; the thread's uncaught-exception handler reports it.
                throw e;
            }
        } finally {
            this.workers.remove(Thread.currentThread());
        }
    }

    /**
     * Adopts a new terminal size for rendering.
     *
     * <p>The buffer itself is replaced lazily by the next {@link #render()}; forgetting the shown
     * frame makes that render paint the whole screen.</p>
     *
     * @param resized the new size; must not be {@code null}
     */
    private void applyResize(@NotNull final ResizeEvent resized) {
        this.size = resized;
        // The terminal may have reflowed its content, so the next frame is painted in full.
        this.shown = null;
    }

    /**
     * Renders the program into the buffer and writes the difference to the frame the terminal
     * shows, in one write.
     *
     * <p>A frame without differences writes nothing. Only called after the initial size has been
     * applied.</p>
     *
     * @throws IOException if writing to the terminal fails
     */
    @Blocking
    private void render() throws IOException {
        if (this.buffer == null || this.buffer.width() != this.size.columns()
                || this.buffer.height() != this.size.rows()) {
            this.buffer = new ScreenBuffer(this.size.columns(), this.size.rows());
        }
        this.buffer.clear();
        this.program.render(this.buffer);
        final Frame next = this.buffer.toFrame();
        final Diff diff = this.shown == null ? Diff.full(next) : Diff.between(this.shown, next);
        final byte[] bytes = AnsiWriter.encode(diff);
        if (bytes.length > 0) {
            write(bytes);
        }
        this.shown = next;
    }

    /**
     * Writes bytes to the terminal under the output lock, unless the shutdown hook has already
     * reset the session modes.
     *
     * <p>Every write of the event loop thread goes through here, so the hook's reset is never
     * followed by output that would switch a mode on again.</p>
     *
     * @param bytes the bytes to write in full; must not be {@code null}
     * @throws IOException if the terminal write fails
     */
    @Blocking
    private void write(@NotNull final byte[] bytes) throws IOException {
        this.outputLock.lock();
        try {
            // The shutdown hook may have reset the session modes concurrently; once it has, the
            // session is ending and nothing further may be written to the terminal.
            if (this.restoredEarly.get()) {
                return;
            }
            this.terminal.channel().write(bytes, 0, bytes.length);
        } finally {
            this.outputLock.unlock();
        }
    }

    /**
     * Records a failure of the session on the event loop thread.
     *
     * <p>The first failure is the one {@code run} throws, as the same instance; later ones are
     * attached to it as suppressed. The first failure reported a second time is not attached,
     * because a throwable cannot suppress itself.</p>
     *
     * @param thrown the failure; must not be {@code null}
     */
    @SuppressWarnings("ReferenceEquality")
    private void addFailure(@NotNull final Throwable thrown) {
        final Throwable primary = this.failure;
        if (primary == null) {
            this.failure = thrown;
        } else if (primary != thrown) {
            primary.addSuppressed(thrown);
        }
    }

    /**
     * Undoes the session - timers and workers, session modes, raw mode, input thread, shutdown
     * hook - and releases every thread waiting for its end.
     *
     * <p>Each step runs through {@link #attempt}, so a failing step does not skip the ones after
     * it. The reader thread is joined before the queue and {@link #lateFailures} are drained, so no
     * failure it reports is lost. The state becomes {@code DONE} and {@link #finished} is counted
     * down on every path. Each argument is {@code null} if the session ended before acquiring
     * it.</p>
     *
     * @param raw          the raw mode handle to close; may be {@code null}
     * @param hook         the registered shutdown hook to remove; may be {@code null}
     * @param reader       the input reader to stop; may be {@code null}
     * @param readerThread the thread running {@code reader}, to join; may be {@code null}
     */
    @Blocking
    private void teardown(@Nullable final RawModeHandle raw, @Nullable final Thread hook,
                          @Nullable final InputReader reader, @Nullable final Thread readerThread) {
        try {
            this.stopRequested = true;
            attempt(() -> {
                if (this.scheduler != null) {
                    this.scheduler.close();
                }
            });
            attempt(() -> this.workers.forEach(Thread::interrupt));
            if (this.sessionModesActive.compareAndSet(true, false)) {
                attempt(() -> write(TerminalModes.leaveSession()));
            }
            if (raw != null) {
                attempt(raw::close);
            }
            if (reader != null) {
                reader.requestStop();
                if (readerThread != null) {
                    attempt(() -> joinUninterruptibly(readerThread));
                }
            }
            // The reader and scheduler have ended: collect failures that no longer reached the
            // loop, so that none of them is lost.
            for (final Signal pending : this.queue) {
                if (pending instanceof Failure(Throwable cause)) {
                    addFailure(cause);
                }
            }
            this.queue.clear();
            this.lateFailures.forEach(this::addFailure);
            if (hook != null) {
                attempt(() -> removeShutdownHook(hook));
            }
        } finally {
            this.state.set(State.DONE);
            this.finished.countDown();
        }
    }

    /**
     * Runs one teardown step and records its failure, so that every later step still runs; this
     * is the top of the event loop thread's cleanup, where failures are aggregated for
     * {@code run}.
     *
     * @param step the step to run; must not be {@code null}
     */
    private void attempt(@NotNull final TeardownStep step) {
        try {
            step.run();
        } catch (final Throwable t) {
            addFailure(t);
        }
    }

    /**
     * Removes the loop's shutdown hook at the end of a session.
     *
     * <p>Removal is refused while the JVM is already shutting down; that is not a failure, because
     * the hook runs then and shares the one-time restore with the teardown.</p>
     *
     * @param hook the registered hook; must not be {@code null}
     */
    private static void removeShutdownHook(@NotNull final Thread hook) {
        try {
            Runtime.getRuntime().removeShutdownHook(hook);
        } catch (final IllegalStateException shutdownInProgress) {
            // The JVM is already shutting down, which runs the hook anyway; the hook and this
            // teardown share one restore, so nothing is left undone and nothing failed.
        }
    }

    /**
     * Waits until a thread has ended, without giving up on interruption.
     *
     * <p>The teardown must not report the terminal restored while the input thread may still use
     * it, so an interrupt is remembered and the interrupt status is set again after the join.</p>
     *
     * @param thread the thread to wait for; must not be {@code null}
     */
    @Blocking
    private static void joinUninterruptibly(@NotNull final Thread thread) {
        boolean interrupted = false;
        while (true) {
            try {
                thread.join();
                break;
            } catch (final InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Configures and creates an {@link EventLoop}.
     *
     * <p>Every setting has a default, so {@code EventLoop.builder(terminal).build()} is a complete
     * configuration. {@link #build()} may be called repeatedly; each call creates a new,
     * independent loop with the settings at that moment.</p>
     *
     * <h2>Settings - Quick Reference</h2>
     * <ul>
     *   <li>{@link #theme(Theme)} - the theme in the {@link AetherContext}; default
     *       {@link Theme#dark()};</li>
     *   <li>{@link #escapeTimeout(Duration)} - how long a started escape sequence may wait for its
     *       next byte; default {@link InputDecoder#DEFAULT_ESCAPE_TIMEOUT};</li>
     *   <li>{@link #pollInterval(Duration)} - the longest wait of one terminal read; default
     *       {@link EventLoop#DEFAULT_POLL_INTERVAL}.</li>
     * </ul>
     *
     * <h2>Thread Safety</h2>
     * <p>Not thread-safe; configure and build on one thread. The loops it builds are
     * independent of it.</p>
     *
     * <h2>Putting It Together — A Realistic Example</h2>
     * <pre>{@code
     * EventLoop.Builder builder = EventLoop.builder(terminal)
     *         .theme(Theme.light())
     *         .escapeTimeout(Duration.ofMillis(30))
     *         .pollInterval(Duration.ofMillis(50));
     * try (EventLoop loop = builder.build()) {
     *     loop.run(program);
     * }
     * }</pre>
     *
     * @author Erik Pförtner
     * @see EventLoop#builder(Terminal)
     */
    public static final class Builder {

        /** The longest {@link Duration} that {@link Duration#toNanos()} can express without overflow. */
        @NotNull
        private static final Duration MAX_NANOS = Duration.ofNanos(Long.MAX_VALUE);

        /** The terminal the built loops run on. */
        @NotNull
        private final Terminal terminal;

        /** The theme of the built loops; {@link Theme#dark()} unless set. */
        @NotNull
        private Theme theme = Theme.dark();

        /** The escape timeout of the built loops; {@link InputDecoder#DEFAULT_ESCAPE_TIMEOUT} unless set. */
        @NotNull
        private Duration escapeTimeout = InputDecoder.DEFAULT_ESCAPE_TIMEOUT;

        /** The poll interval of the built loops; {@link EventLoop#DEFAULT_POLL_INTERVAL} unless set. */
        @NotNull
        private Duration pollInterval = DEFAULT_POLL_INTERVAL;

        /** The monotonic clock of the built loops; {@link System#nanoTime()} unless replaced by a test. */
        @NotNull
        private LongSupplier nanoClock = System::nanoTime;

        /** The wall clock of the built loops; the system clock unless replaced by a test. */
        @NotNull
        private InstantSource instantSource = InstantSource.system();

        /**
         * Creates a builder with default settings; applications obtain one through
         * {@link EventLoop#builder(Terminal)}.
         *
         * @param terminal the terminal the built loops run on; must not be {@code null}
         * @throws NullPointerException if {@code terminal} is {@code null}
         */
        private Builder(@NotNull final Terminal terminal) {
            this.terminal = Objects.requireNonNull(terminal, "terminal");
        }

        /**
         * Sets the theme that {@link AetherContext#current()} reports during the session.
         *
         * <h4>Example</h4>
         * <pre>{@code
         * EventLoop loop = EventLoop.builder(terminal).theme(Theme.light()).build();
         * }</pre>
         *
         * @param theme the theme; must not be {@code null}
         * @return this builder
         * @throws NullPointerException if {@code theme} is {@code null}
         */
        @Contract("_ -> this")
        @NotNull
        public Builder theme(@NotNull final Theme theme) {
            this.theme = Objects.requireNonNull(theme, "theme");
            return this;
        }

        /**
         * Sets how long a started escape sequence may wait for its next byte before it is
         * resolved as keys.
         *
         * <p>A lone Escape press is delivered after this delay. Shorter values make Escape more
         * responsive; longer values keep sequences intact over slow connections.
         * {@link Duration#ZERO} is accepted and resolves an incomplete sequence at the next
         * read.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * EventLoop loop = EventLoop.builder(terminal).escapeTimeout(Duration.ofMillis(25)).build();
         * }</pre>
         *
         * @param timeout the escape timeout; must not be {@code null} or negative and must be
         *                expressible in nanoseconds as a {@code long}
         * @return this builder
         * @throws NullPointerException     if {@code timeout} is {@code null}
         * @throws IllegalArgumentException if {@code timeout} is negative or too large to express
         *                                  in nanoseconds
         */
        @Contract("_ -> this")
        @NotNull
        public Builder escapeTimeout(@NotNull final Duration timeout) {
            Objects.requireNonNull(timeout, "timeout");
            if (timeout.isNegative()) {
                throw new IllegalArgumentException("escapeTimeout must not be negative: " + timeout);
            }
            if (timeout.compareTo(MAX_NANOS) > 0) {
                throw new IllegalArgumentException("escapeTimeout is too large to express in nanoseconds: " + timeout);
            }
            this.escapeTimeout = timeout;
            return this;
        }

        /**
         * Sets the longest time one terminal read waits.
         *
         * <p>The interval bounds how quickly a resize is noticed and how long stopping a session
         * waits for the input thread. Intervals below one millisecond are accepted; the terminal
         * waits at least one millisecond per read.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * EventLoop loop = EventLoop.builder(terminal).pollInterval(Duration.ofMillis(50)).build();
         * }</pre>
         *
         * @param interval the poll interval; must not be {@code null}, must be positive and at most
         *                 {@link EventLoop#MAX_POLL_INTERVAL}
         * @return this builder
         * @throws NullPointerException     if {@code interval} is {@code null}
         * @throws IllegalArgumentException if {@code interval} is zero, negative or longer than
         *                                  {@link EventLoop#MAX_POLL_INTERVAL}
         */
        @Contract("_ -> this")
        @NotNull
        public Builder pollInterval(@NotNull final Duration interval) {
            Objects.requireNonNull(interval, "interval");
            if (interval.isNegative() || interval.isZero() || interval.compareTo(MAX_POLL_INTERVAL) > 0) {
                throw new IllegalArgumentException(
                        "pollInterval must be positive and at most " + MAX_POLL_INTERVAL + ": " + interval);
            }
            this.pollInterval = interval;
            return this;
        }

        /**
         * Replaces the monotonic and wall clocks; for tests.
         *
         * <p>Applications have no reason to change the clocks, so this is not public API; tests use
         * it to make timer instants predictable.</p>
         *
         * @param nanoClock     the monotonic clock in nanoseconds for input timeouts and timers;
         *                      must not be {@code null}
         * @param instantSource the wall clock that stamps fired timers; must not be {@code null}
         * @return this builder
         * @throws NullPointerException if {@code nanoClock} or {@code instantSource} is {@code null}
         */
        @VisibleForTesting
        @Contract("_, _ -> this")
        @NotNull
        Builder clocks(@NotNull final LongSupplier nanoClock, @NotNull final InstantSource instantSource) {
            this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
            this.instantSource = Objects.requireNonNull(instantSource, "instantSource");
            return this;
        }

        /**
         * Creates an event loop with the current settings.
         *
         * <p>The loop has not touched the terminal yet; call {@link EventLoop#run(Program)}.</p>
         *
         * <h4>Example</h4>
         * <pre>{@code
         * try (EventLoop loop = EventLoop.builder(terminal).build()) {
         *     loop.run(program);
         * }
         * }</pre>
         *
         * @return a new event loop in its initial state; never {@code null}
         */
        @Contract(value = "-> new", pure = true)
        @NotNull
        public EventLoop build() {
            return new EventLoop(this);
        }
    }
}

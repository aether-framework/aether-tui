package de.splatgames.aether.tui.core;

import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.function.Function;

/**
 * A description of a side effect that the event loop carries out on behalf of a program.
 *
 * <p>{@link Program#update(Msg)} never blocks, sleeps, starts threads or writes to the terminal.
 * It returns a {@code Cmd} instead, and the {@link EventLoop} executes it right after
 * {@code update} returns. Anything that produces a result later - background work, a timer - sends
 * that result back as a new {@link Msg}, which arrives in a later {@code update} call on the event
 * loop thread. This keeps {@code update} synchronous and deterministic: a test calls it with a
 * message and compares the returned command, without threads, clocks or a terminal.</p>
 *
 * <p>{@code Cmd} is a closed hierarchy of records. Commands are created through the static
 * factories; the records are public so that tests and adapters can inspect a command with an
 * exhaustive {@code switch}.</p>
 *
 * <h2>Commands - Quick Reference</h2>
 * <ul>
 *   <li>{@link #none()} ({@link None}) - do nothing;</li>
 *   <li>{@link #batch(Cmd...)} ({@link Batch}) - several commands, executed in order;</li>
 *   <li>{@link #run(Callable, Function, Function)} ({@link Run}) - blocking work on a background
 *       virtual thread, its outcome mapped to a message;</li>
 *   <li>{@link #tick(Duration, Function)} ({@link Tick}) - one message after a delay;</li>
 *   <li>{@link #every(Duration, Function)} ({@link Tick}, aligned) - one message at the next
 *       multiple of an interval, the building block of drift-free animations;</li>
 *   <li>{@link #quit()} ({@link Quit}) - stop the event loop;</li>
 *   <li>{@link #mouseMode(MouseMode)} ({@link SetMouseMode}) - switch mouse reporting.</li>
 * </ul>
 *
 * <h2>Execution Order</h2>
 * <p>The loop executes a command completely before it takes the next message. The elements of a
 * batch are executed in list order, but the work of several {@link Run} commands runs
 * concurrently, so their result messages may arrive in any order. Once a {@link Quit} has been
 * executed, nothing else is executed: later commands of the same batch are skipped, queued
 * messages are discarded, pending ticks never fire and the results of running work are
 * dropped.</p>
 *
 * <h2>Timers and Frame Rate</h2>
 * <p>There is no global frame rate. Each {@code tick} or {@code every} call chooses its own
 * interval, and when no timer is pending the loop does not wake up at all. An animation keeps
 * running by returning {@code Cmd.every(...)} again from the {@code update} that handles its tick,
 * and stops by not doing so.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Commands are immutable apart from the functions they hold and may be created on any thread.
 * The event loop calls those functions: {@code work} on a background thread, all mapping
 * functions on the event loop thread.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * sealed interface AppMsg extends Msg {
 *     record Spin(Instant at) implements AppMsg { }
 *     record Loaded(String text) implements AppMsg { }
 *     record Failed(Exception cause) implements AppMsg { }
 * }
 *
 * @Override
 * public Cmd init() {
 *     return Cmd.batch(
 *             Cmd.run(() -> Files.readString(Path.of("notes.txt")),
 *                     AppMsg.Loaded::new,
 *                     AppMsg.Failed::new),
 *             Cmd.every(Duration.ofMillis(80), AppMsg.Spin::new));
 * }
 *
 * @Override
 * public Cmd update(Msg msg) {
 *     return switch (msg) {
 *         case AppMsg.Spin spin when loading -> {
 *             frame = (frame + 1) % 4;
 *             yield Cmd.every(Duration.ofMillis(80), AppMsg.Spin::new);   // keep spinning
 *         }
 *         case AppMsg.Loaded(String text) -> {
 *             loading = false;                                          // spinner stops
 *             this.text = text;
 *             yield Cmd.none();
 *         }
 *         case AppMsg.Failed failed -> Cmd.quit();
 *         default -> Cmd.none();
 *     };
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see Program
 * @see EventLoop
 * @since 0.1.0
 */
public sealed interface Cmd permits Cmd.None, Cmd.Batch, Cmd.Run, Cmd.Tick, Cmd.Quit, Cmd.SetMouseMode {

    /**
     * Returns the command that does nothing.
     *
     * <p>Every call returns the same instance. Return it from {@code update} when a message needs
     * no side effect.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * @Override
     * public Cmd update(Msg msg) {
     *     count++;
     *     return Cmd.none();
     * }
     * }</pre>
     *
     * @return the shared {@link None} instance; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    static Cmd none() {
        return None.INSTANCE;
    }

    /**
     * Combines commands into one, executed in the given order.
     *
     * <p>The result is normalized: {@link None} elements are dropped (nested batches are kept as
     * they are, not flattened); if no command is left the result is {@link #none()}, if exactly
     * one is left the result is that command, otherwise a {@link Batch} of the remaining commands
     * in their original order.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd both = Cmd.batch(Cmd.mouseMode(MouseMode.BUTTONS), Cmd.tick(Duration.ofSeconds(1), Refresh::new));
     * Cmd single = Cmd.batch(Cmd.none(), Cmd.quit());   // Cmd.quit() itself
     * Cmd nothing = Cmd.batch();                       // Cmd.none()
     * }</pre>
     *
     * @param commands the commands; neither the array nor an element may be {@code null}
     * @return the normalized command; never {@code null}
     * @throws NullPointerException if {@code commands} or one of its elements is {@code null}
     */
    @Contract(pure = true)
    @NotNull
    static Cmd batch(@NotNull final Cmd... commands) {
        Objects.requireNonNull(commands, "commands");
        return batch(Arrays.asList(commands));
    }

    /**
     * Combines a list of commands into one, executed in list order.
     *
     * <p>Normalized exactly like {@link #batch(Cmd...)}. The list is not retained.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * List<Cmd> loads = files.stream()
     *         .map(file -> Cmd.run(() -> Files.readString(file), Loaded::new, Failed::new))
     *         .toList();
     * Cmd all = Cmd.batch(loads);
     * }</pre>
     *
     * @param commands the commands; neither the list nor an element may be {@code null}
     * @return the normalized command; never {@code null}
     * @throws NullPointerException if {@code commands} or one of its elements is {@code null}
     */
    @Contract(pure = true)
    @NotNull
    static Cmd batch(@NotNull final List<? extends @NotNull Cmd> commands) {
        Objects.requireNonNull(commands, "commands");
        final List<Cmd> kept = new ArrayList<>(commands.size());
        for (final Cmd command : List.<Cmd>copyOf(commands)) {
            if (!(command instanceof None)) {
                kept.add(command);
            }
        }
        return switch (kept.size()) {
            case 0 -> none();
            case 1 -> kept.getFirst();
            default -> new Batch(kept);
        };
    }

    /**
     * Runs blocking work on a background virtual thread and turns its outcome into a message.
     *
     * <p>The event loop starts a new virtual thread for {@code work} when it executes the command.
     * The thread sees the loop's {@link AetherContext}. When {@code work} returns a value - which
     * may be {@code null} - the loop calls {@code onSuccess} with it on the event loop thread; when
     * it throws an {@link Exception}, checked or unchecked, the loop calls {@code onFailure} with
     * that exact exception, also on the event loop thread. The message returned by the mapping
     * function is passed to {@link Program#update(Msg)}.</p>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <ul>
     *   <li>An {@link Error} thrown by {@code work} ends the event loop, and
     *       {@link EventLoop#run(Program)} throws it.</li>
     *   <li>A mapping function that throws, or returns {@code null}, ends the event loop the same
     *       way; a {@code null} result is reported as a {@link NullPointerException} with the
     *       message {@code "onSuccess returned null"} or {@code "onFailure returned null"}.</li>
     *   <li>When the event loop stops, running work is interrupted and its outcome is dropped.
     *       Work that should end early checks {@link Thread#isInterrupted()} or calls an
     *       interruptible method.</li>
     * </ul>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd load = Cmd.run(
     *         () -> httpClient.send(request, HttpResponse.BodyHandlers.ofString()).body(),
     *         body -> new Loaded(body),
     *         failure -> new LoadFailed(failure.getMessage()));
     * }</pre>
     *
     * <h4>Performance Notes</h4>
     * <p>One virtual thread per command; thousands of concurrent commands are cheap as long as the
     * work blocks in Java I/O or waits rather than in native code.</p>
     *
     * @param work      the blocking operation; must not be {@code null}
     * @param onSuccess maps the value of {@code work} to a message; must not be {@code null} and
     *                  must not return {@code null}
     * @param onFailure maps an exception of {@code work} to a message; must not be {@code null}
     *                  and must not return {@code null}
     * @param <T>       the type of the work's value
     * @return a {@link Run} command; never {@code null}
     * @throws NullPointerException if an argument is {@code null}; the message names it
     */
    @Contract(value = "_, _, _ -> new", pure = true)
    @NotNull
    static <T> Cmd run(@NotNull final Callable<? extends T> work,
                       @NotNull final Function<? super T, ? extends Msg> onSuccess,
                       @NotNull final Function<? super Exception, ? extends Msg> onFailure) {
        return new Run<T>(work, onSuccess, onFailure);
    }

    /**
     * Delivers one message after a delay.
     *
     * <p>The delay starts when the event loop executes the command. When it has passed, the loop
     * calls {@code message} with the current time on the event loop thread and passes the result
     * to {@link Program#update(Msg)}. {@link Duration#ZERO} delivers the message as soon as
     * possible, but always in a later {@code update} call. Very long delays are accepted; delays
     * beyond about 146 years are treated as 146 years.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * record HideToast(Instant at) implements Msg { }
     *
     * Cmd hideLater = Cmd.tick(Duration.ofSeconds(3), HideToast::new);
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>A {@code null} result of {@code message} ends the event loop with a
     * {@link NullPointerException} whose message is {@code "tick message returned null"}.</p>
     *
     * @param delay   how long to wait; must not be {@code null} or negative
     * @param message maps the time the tick fired to a message; must not be {@code null} and must
     *                not return {@code null}
     * @return a {@link Tick} command that is not aligned; never {@code null}
     * @throws NullPointerException     if {@code delay} or {@code message} is {@code null}
     * @throws IllegalArgumentException if {@code delay} is negative
     */
    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    static Cmd tick(@NotNull final Duration delay,
                    @NotNull final Function<? super Instant, ? extends Msg> message) {
        return new Tick(delay, false, message);
    }

    /**
     * Delivers one message at the next multiple of {@code interval}.
     *
     * <p>The event loop keeps one monotonic time line for all timers. This command fires at the
     * first multiple of {@code interval} on that line that lies strictly after the moment the
     * command is executed. Re-issuing the same command from the {@code update} that handles its
     * message therefore produces a periodic tick whose deadlines do not drift, however long each
     * {@code update} takes; a tick that is late fires once and does not try to catch up. Several
     * animations with the same interval tick together.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * record Spin(Instant at) implements Msg { }
     *
     * @Override
     * public Cmd update(Msg msg) {
     *     if (msg instanceof Spin && spinning) {
     *         frame++;
     *         return Cmd.every(Duration.ofMillis(100), Spin::new);   // next frame
     *     }
     *     return Cmd.none();                                         // not re-issued: stops
     * }
     * }</pre>
     *
     * <h4>Field-Level Diagnostics</h4>
     * <p>A {@code null} result of {@code message} ends the event loop with a
     * {@link NullPointerException} whose message is {@code "tick message returned null"}.</p>
     *
     * @param interval the period; must not be {@code null}, zero or negative
     * @param message  maps the time the tick fired to a message; must not be {@code null} and must
     *                 not return {@code null}
     * @return an aligned {@link Tick} command; never {@code null}
     * @throws NullPointerException     if {@code interval} or {@code message} is {@code null}
     * @throws IllegalArgumentException if {@code interval} is zero or negative
     */
    @Contract(value = "_, _ -> new", pure = true)
    @NotNull
    static Cmd every(@NotNull final Duration interval,
                     @NotNull final Function<? super Instant, ? extends Msg> message) {
        Objects.requireNonNull(interval, "interval");
        if (interval.isNegative() || interval.isZero()) {
            throw new IllegalArgumentException("interval must be positive: " + interval);
        }
        return new Tick(interval, true, message);
    }

    /**
     * Returns the command that stops the event loop.
     *
     * <p>Every call returns the same instance. After executing it the loop executes nothing else,
     * discards queued messages, does not render again, restores the terminal and lets
     * {@link EventLoop#run(Program)} return normally - unless a failure is still pending when the
     * loop stops. A terminal or scheduler failure that arrives after the stop was requested, or a
     * failure still queued, is never discarded: {@code run} throws it after restoring the terminal,
     * exactly as if it had arrived before the quit.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * if (msg instanceof Msg.Input(KeyEvent.CharKey(int codePoint, Modifiers modifiers))
     *         && codePoint == 'q') {
     *     return Cmd.quit();
     * }
     * }</pre>
     *
     * @return the shared {@link Quit} instance; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    static Cmd quit() {
        return Quit.INSTANCE;
    }

    /**
     * Switches which mouse actions the terminal reports.
     *
     * <p>The event loop writes the change to the terminal when it executes the command. Asking for
     * the mode that is already active writes nothing. Reporting is {@link MouseMode#OFF} when the
     * session starts and is switched off when it ends.</p>
     *
     * <h4>Example</h4>
     * <pre>{@code
     * Cmd enableHover = Cmd.mouseMode(MouseMode.ALL_MOTION);
     * }</pre>
     *
     * @param mode the mode to switch to; must not be {@code null}
     * @return a {@link SetMouseMode} command; never {@code null}
     * @throws NullPointerException if {@code mode} is {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    static Cmd mouseMode(@NotNull final MouseMode mode) {
        return new SetMouseMode(mode);
    }

    /**
     * The command that does nothing.
     *
     * <p>All instances are equal; {@link Cmd#none()} returns a shared one.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * boolean idle = Cmd.none() instanceof Cmd.None; // true
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @author Erik Pförtner
     */
    record None() implements Cmd {

        /**
         * The instance {@link Cmd#none()} returns.
         *
         * <p>A record without components has no state, so one shared instance serves every call
         * and saves an allocation per {@code update} that has nothing to do.</p>
         */
        @NotNull
        private static final None INSTANCE = new None();
    }

    /**
     * Several commands, executed in list order on the event loop thread.
     *
     * <p>The constructor accepts any number of commands, including none, one and nested batches,
     * without normalizing them; {@link Cmd#batch(List)} is the normalizing factory. When a
     * {@link Quit} element is executed, the elements after it are skipped.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * Cmd.Batch batch = new Cmd.Batch(List.of(Cmd.mouseMode(MouseMode.OFF), Cmd.quit()));
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable; the list is an unmodifiable copy.</p>
     *
     * @param commands the commands in execution order; must not be {@code null} or contain
     *                 {@code null}
     * @author Erik Pförtner
     */
    record Batch(@NotNull List<Cmd> commands) implements Cmd {

        /**
         * Validates and copies the commands.
         *
         * @param commands the commands in execution order; must not be {@code null} or contain
         *                 {@code null}; later changes to the list do not affect the batch
         * @throws NullPointerException if {@code commands} or one of its elements is {@code null}
         */
        public Batch {
            Objects.requireNonNull(commands, "commands");
            commands = List.copyOf(commands);
        }

        /**
         * Returns the commands in execution order.
         *
         * @return the unmodifiable, already validated list of commands
         */
        @Override
        @NotNull
        @Unmodifiable
        public List<Cmd> commands() {
            return this.commands;
        }
    }

    /**
     * Blocking work on a background virtual thread, with the functions that map its outcome to a
     * message.
     *
     * <p>See {@link Cmd#run(Callable, Function, Function)} for the execution semantics: the work
     * runs on its own virtual thread with the loop's {@link AetherContext} bound, both mapping
     * functions run on the event loop thread, an {@link Error} or a failing mapping function ends
     * the loop, and work still running when the loop stops is interrupted and its outcome
     * dropped.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * Cmd.Run<String> run = new Cmd.Run<>(() -> "done", Done::new, Failed::new);
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable references; the functions themselves are called by the event loop as described
     * above.</p>
     *
     * @param work      the blocking operation; must not be {@code null}
     * @param onSuccess maps the value of {@code work}, possibly {@code null}, to a message; must
     *                  not be {@code null}
     * @param onFailure maps an exception thrown by {@code work} to a message; must not be
     *                  {@code null}
     * @param <T>       the type of the work's value
     * @author Erik Pförtner
     */
    record Run<T>(@NotNull Callable<? extends T> work,
                  @NotNull Function<? super T, ? extends Msg> onSuccess,
                  @NotNull Function<? super Exception, ? extends Msg> onFailure) implements Cmd {

        /**
         * Validates the components.
         *
         * @param work      the blocking operation; must not be {@code null}
         * @param onSuccess the success mapping; must not be {@code null}
         * @param onFailure the failure mapping; must not be {@code null}
         * @throws NullPointerException if a component is {@code null}; the message names it
         */
        public Run {
            Objects.requireNonNull(work, "work");
            Objects.requireNonNull(onSuccess, "onSuccess");
            Objects.requireNonNull(onFailure, "onFailure");
        }
    }

    /**
     * One message after a delay, or at the next multiple of an interval.
     *
     * <p>When {@code aligned} is {@code false}, the message is due {@code delay} after the event
     * loop executes the command ({@link Cmd#tick(Duration, Function)}). When {@code aligned} is
     * {@code true}, {@code delay} is an interval and the message is due at its first multiple on
     * the loop's timer line strictly after execution ({@link Cmd#every(Duration, Function)}). When
     * due, {@code message} is called on the event loop thread with the time the tick fired; ticks
     * that fire together receive the same instant and are delivered in the order they were
     * scheduled. Ticks still pending when the loop stops are discarded.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * Cmd.Tick blink = new Cmd.Tick(Duration.ofMillis(500), true, Blink::new);
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable references; {@code message} is called on the event loop thread.</p>
     *
     * @param delay   the delay, or the interval when aligned; must not be {@code null} or
     *                negative, and not zero when aligned
     * @param aligned whether the tick aligns to multiples of {@code delay}
     * @param message maps the time the tick fired to a message; must not be {@code null}
     * @author Erik Pförtner
     */
    record Tick(@NotNull Duration delay, boolean aligned,
                @NotNull Function<? super Instant, ? extends Msg> message) implements Cmd {

        /**
         * Validates the components.
         *
         * @param delay   the delay or interval; must not be {@code null} or negative, and not zero
         *                when {@code aligned}
         * @param aligned whether the tick aligns to multiples of {@code delay}
         * @param message the message function; must not be {@code null}
         * @throws NullPointerException     if {@code delay} or {@code message} is {@code null}
         * @throws IllegalArgumentException if {@code delay} is negative, or zero while
         *                                  {@code aligned}
         */
        public Tick {
            Objects.requireNonNull(delay, "delay");
            Objects.requireNonNull(message, "message");
            if (delay.isNegative()) {
                throw new IllegalArgumentException("delay must not be negative: " + delay);
            }
            if (aligned && delay.isZero()) {
                throw new IllegalArgumentException("interval must be positive: " + delay);
            }
        }
    }

    /**
     * The command that stops the event loop.
     *
     * <p>All instances are equal; {@link Cmd#quit()} returns a shared one.</p>
     *
     * <h2>Example</h2>
     * <pre>{@code
     * boolean stops = Cmd.quit() instanceof Cmd.Quit; // true
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @author Erik Pförtner
     */
    record Quit() implements Cmd {

        /**
         * The instance {@link Cmd#quit()} returns.
         *
         * <p>A record without components has no state, so one shared instance serves every
         * call.</p>
         */
        @NotNull
        private static final Quit INSTANCE = new Quit();
    }

    /**
     * Switch mouse reporting to a mode.
     *
     * <h2>Example</h2>
     * <pre>{@code
     * Cmd.SetMouseMode off = new Cmd.SetMouseMode(MouseMode.OFF);
     * }</pre>
     *
     * <h2>Thread Safety</h2>
     * <p>Immutable.</p>
     *
     * @param mode the mode to switch to; must not be {@code null}
     * @author Erik Pförtner
     */
    record SetMouseMode(@NotNull MouseMode mode) implements Cmd {

        /**
         * Validates the mode.
         *
         * @param mode the mode to switch to; must not be {@code null}
         * @throws NullPointerException if {@code mode} is {@code null}
         */
        public SetMouseMode {
            Objects.requireNonNull(mode, "mode");
        }
    }
}

package de.splatgames.aether.tui.core;

import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.VisibleForTesting;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.OptionalLong;
import java.util.PriorityQueue;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * The timer queue behind {@link Cmd#tick} and {@link Cmd#every}, run by one virtual thread.
 *
 * <p>All deadlines live on one time line that starts at the clock reading taken on construction,
 * so aligned ticks of the same interval coincide and a re-issued aligned tick never drifts: its
 * deadline is a multiple of the interval, not "now plus interval". The thread waits on a
 * {@link Condition} - with a timeout until the earliest deadline, or without one while nothing is
 * pending - so it never busy-waits and does not wake at all while no animation runs. Every wake
 * re-checks the queue, which covers spurious wake-ups and early timeouts.</p>
 *
 * <p>It is package-private because applications schedule only through commands; the callbacks
 * only enqueue for the event loop, so no application code runs on this thread.</p>
 *
 * <p>Arithmetic is saturating: deadlines are clamped to {@link #MAX_DELAY_NANOS} after the current
 * time and never overflow, whatever the clock's absolute readings are. A clock that goes
 * backwards only postpones deadlines.</p>
 *
 * <p>Thread safety: {@link #schedule}, {@link #close}, {@link #takeDue} and {@link #nanosUntilNext}
 * may be called from any thread; the entries, the sequence counter and the lifecycle fields are
 * guarded by {@code lock}.</p>
 *
 * @author Erik Pförtner
 * @see Cmd#tick
 * @see Cmd#every
 * @since 0.1.0
 */
final class FrameScheduler implements AutoCloseable {

    /**
     * About 146 years. Longer delays are clamped to it, which keeps {@link Duration#toNanos()} from
     * overflowing (it does beyond about 292 years) and no real deadline is that far away.
     */
    @VisibleForTesting
    static final long MAX_DELAY_NANOS = 1L << 62;

    /** {@link #MAX_DELAY_NANOS} as a duration, compared with a tick's delay before converting it. */
    @NotNull
    private static final Duration MAX_DELAY = Duration.ofNanos(MAX_DELAY_NANOS);

    /**
     * A pending timer.
     *
     * <p>The sequence number breaks ties between equal deadlines, because {@link PriorityQueue}
     * does not keep insertion order: ticks due at the same moment fire in the order they were
     * scheduled.</p>
     *
     * @param key      the deadline in nanoseconds on the time line that starts at {@link #epoch}
     * @param sequence the order in which the timer was scheduled, unique per scheduler
     * @param tick     the command that scheduled the timer; never {@code null}
     */
    private record Entry(long key, long sequence, @NotNull Cmd.Tick tick) {
    }

    /** The monotonic clock in nanoseconds that deadlines are measured against. */
    @NotNull
    private final LongSupplier nanoClock;

    /** The wall clock read once for each group of timers that fire together. */
    @NotNull
    private final InstantSource instantSource;

    /** Receives each due tick with the instant it fired; called on the scheduler thread without the lock. */
    @NotNull
    private final BiConsumer<Cmd.Tick, Instant> onFire;

    /** Receives a failure that ends the scheduler thread, such as an exception thrown by {@link #onFire}. */
    @NotNull
    private final Consumer<Throwable> onFailure;

    /** The clock reading on construction: time zero of every deadline. */
    private final long epoch;

    /** Guards the entries, the sequence counter and the lifecycle fields. */
    @NotNull
    private final ReentrantLock lock = new ReentrantLock();

    /** Signaled when a timer is scheduled or the scheduler is closed, so the thread re-checks. */
    @NotNull
    private final Condition changed = this.lock.newCondition();

    /**
     * The pending timers, earliest deadline first and in schedule order among equal deadlines;
     * guarded by {@link #lock}.
     */
    @NotNull
    private final PriorityQueue<Entry> entries = new PriorityQueue<>(
            Comparator.comparingLong(Entry::key).thenComparingLong(Entry::sequence));

    /** The sequence number of the next scheduled timer; guarded by {@link #lock}. */
    private long nextSequence;

    /** Whether {@link #close()} has been called; never cleared. Guarded by {@link #lock}. */
    private boolean closed;

    /** The scheduler thread, or {@code null} until {@link #start()}; guarded by {@link #lock}. */
    @Nullable
    private Thread thread;

    /**
     * Creates a scheduler whose time line starts at the current reading of {@code nanoClock}.
     *
     * <p>No thread is started; timers may be scheduled before {@link #start()}, and the time line
     * starts on construction, not at the start.</p>
     *
     * @param nanoClock     the monotonic clock in nanoseconds; must not be {@code null}
     * @param instantSource the wall clock that stamps fired ticks; must not be {@code null}
     * @param onFire        receives each due tick and the instant it fired, on the scheduler thread;
     *                      must not be {@code null}
     * @param onFailure     receives a failure that ends the scheduler thread; must not be
     *                      {@code null}
     * @throws NullPointerException if any argument is {@code null}
     */
    FrameScheduler(@NotNull final LongSupplier nanoClock, @NotNull final InstantSource instantSource,
                   @NotNull final BiConsumer<Cmd.Tick, Instant> onFire,
                   @NotNull final Consumer<Throwable> onFailure) {
        this.nanoClock = Objects.requireNonNull(nanoClock, "nanoClock");
        this.instantSource = Objects.requireNonNull(instantSource, "instantSource");
        this.onFire = Objects.requireNonNull(onFire, "onFire");
        this.onFailure = Objects.requireNonNull(onFailure, "onFailure");
        this.epoch = nanoClock.getAsLong();
    }

    /**
     * Adds a timer for a tick command and wakes the scheduler thread.
     *
     * <p>A non-aligned tick is due its delay after now. An aligned tick is due at the next multiple
     * of its interval on the time line, strictly after now, so a tick re-issued when it fires keeps
     * its phase. Delays of {@link #MAX_DELAY_NANOS} and more are clamped. After {@link #close()} the
     * tick is ignored.</p>
     *
     * @param tick the tick to schedule; must not be {@code null}
     * @throws NullPointerException if {@code tick} is {@code null}
     */
    void schedule(@NotNull final Cmd.Tick tick) {
        Objects.requireNonNull(tick, "tick");
        this.lock.lock();
        try {
            if (this.closed) {
                return;
            }
            final long elapsed = elapsed();
            final long delay = tick.delay().compareTo(MAX_DELAY) >= 0 ? MAX_DELAY_NANOS : tick.delay().toNanos();
            final long key;
            if (tick.aligned()) {
                key = saturatingMultiply(saturatingAdd(Math.floorDiv(elapsed, delay), 1L), delay);
            } else {
                key = saturatingAdd(elapsed, delay);
            }
            this.entries.add(new Entry(key, this.nextSequence++, tick));
            this.changed.signal();
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * Returns how long the scheduler thread may wait before the earliest timer is due.
     *
     * <p>It is package-private so that the deadline arithmetic can be tested with a fake clock and
     * without a thread.</p>
     *
     * @return the nanoseconds until the earliest deadline, {@code 0} if it has passed, or an empty
     *         value if no timer is pending; never {@code null}
     */
    @VisibleForTesting
    @NotNull
    OptionalLong nanosUntilNext() {
        this.lock.lock();
        try {
            final Entry first = this.entries.peek();
            if (first == null) {
                return OptionalLong.empty();
            }
            return OptionalLong.of(Math.max(0L, saturatingSubtract(first.key(), elapsed())));
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * Removes and returns every timer whose deadline has passed, earliest first and in schedule
     * order among equal deadlines.
     *
     * <p>It is package-private so that the deadline arithmetic can be tested with a fake clock and
     * without a thread.</p>
     *
     * @return a new, modifiable list of the due ticks, empty if none is due; never {@code null}
     */
    @VisibleForTesting
    @Contract("-> new")
    @NotNull
    List<Cmd.Tick> takeDue() {
        this.lock.lock();
        try {
            final long elapsed = elapsed();
            final List<Cmd.Tick> due = new ArrayList<>();
            while (!this.entries.isEmpty() && this.entries.peek().key() <= elapsed) {
                due.add(this.entries.poll().tick());
            }
            return due;
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * Starts the scheduler thread, a virtual thread named {@code aether-frame-scheduler}.
     *
     * <p>Separate from the constructor so that a scheduler can be exercised without a thread.</p>
     *
     * @throws IllegalStateException if the scheduler is closed or already started
     */
    void start() {
        this.lock.lock();
        try {
            if (this.closed) {
                throw new IllegalStateException("frame scheduler is closed");
            }
            if (this.thread != null) {
                throw new IllegalStateException("frame scheduler already started");
            }
            this.thread = Thread.ofVirtual().name("aether-frame-scheduler").unstarted(this::loop);
            this.thread.start();
        } finally {
            this.lock.unlock();
        }
    }

    /**
     * Drops every pending timer, stops the scheduler thread and waits for it to end.
     *
     * <p>Idempotent, and valid before {@link #start()}. Called from any other thread, it returns
     * only after the scheduler thread has ended, so no tick fires afterwards. Called from the
     * scheduler thread itself - from {@code onFire} - it does not wait for itself, and the rest of
     * the ticks that fire together with the current one are still delivered. An interrupt while
     * waiting does not cut the wait short; the interrupt status is set again before returning.</p>
     */
    @Override
    @Blocking
    public void close() {
        final Thread started;
        this.lock.lock();
        try {
            this.closed = true;
            this.entries.clear();
            this.changed.signalAll();
            started = this.thread;
        } finally {
            this.lock.unlock();
        }
        if (started != null && started != Thread.currentThread()) {
            joinUninterruptibly(started);
        }
    }

    /**
     * The body of the scheduler thread: fires due ticks and waits for the next deadline until
     * closed.
     *
     * <p>The lock is released while the callbacks run, so that {@link #schedule} on another thread
     * never waits for a callback to return. Interruption ends the
     * thread quietly with the interrupt status set; any other failure is passed to
     * {@code onFailure}, because this is the top of the thread.</p>
     */
    @Blocking
    private void loop() {
        try {
            this.lock.lock();
            try {
                while (!this.closed) {
                    final List<Cmd.Tick> due = takeDue();
                    if (!due.isEmpty()) {
                        this.lock.unlock();
                        try {
                            final Instant at = this.instantSource.instant();
                            for (final Cmd.Tick tick : due) {
                                this.onFire.accept(tick, at);
                            }
                        } finally {
                            this.lock.lock();
                        }
                        continue;
                    }
                    final OptionalLong wait = nanosUntilNext();
                    if (wait.isEmpty()) {
                        this.changed.await();
                    } else {
                        this.changed.awaitNanos(wait.getAsLong());
                    }
                }
            } finally {
                this.lock.unlock();
            }
        } catch (final InterruptedException e) {
            // Interruption is a request to end this thread; close() is the regular way.
            Thread.currentThread().interrupt();
        } catch (final Throwable t) {
            this.onFailure.accept(t);
        }
    }

    /**
     * Returns the time since construction on the scheduler's time line.
     *
     * <p>Called with {@link #lock} held.</p>
     *
     * @return the nanoseconds elapsed since {@link #epoch}; negative if the clock went backwards
     */
    private long elapsed() {
        // Wrapping subtraction keeps the time line correct even if the clock's readings pass
        // Long.MAX_VALUE between construction and now.
        return this.nanoClock.getAsLong() - this.epoch;
    }

    /**
     * Waits until a thread has ended, without giving up on interruption.
     *
     * <p>{@link #close()} promises another thread that no tick fires after it returns, so an
     * interrupt cannot cut the wait short; it is remembered and the interrupt status is set again
     * afterwards.</p>
     *
     * @param thread the thread to wait for; must not be {@code null}
     */
    @Blocking
    private static void joinUninterruptibly(@NotNull final Thread thread) {
        boolean interrupted = false;
        try {
            while (true) {
                try {
                    thread.join();
                    return;
                } catch (final InterruptedException e) {
                    interrupted = true;
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Adds two values, clamping to the {@code long} range instead of wrapping on overflow.
     *
     * @param a the first summand
     * @param b the second summand
     * @return {@code a + b}, or {@link Long#MIN_VALUE} or {@link Long#MAX_VALUE} if the exact sum
     *         is outside the {@code long} range
     */
    @Contract(pure = true)
    private static long saturatingAdd(final long a, final long b) {
        final long sum = a + b;
        if (((a ^ sum) & (b ^ sum)) < 0) {
            return a < 0 ? Long.MIN_VALUE : Long.MAX_VALUE;
        }
        return sum;
    }

    /**
     * Subtracts two values, clamping to the {@code long} range instead of wrapping on overflow.
     *
     * @param a the minuend
     * @param b the subtrahend
     * @return {@code a - b}, or {@link Long#MIN_VALUE} or {@link Long#MAX_VALUE} if the exact
     *         difference is outside the {@code long} range
     */
    @Contract(pure = true)
    private static long saturatingSubtract(final long a, final long b) {
        final long difference = a - b;
        if (((a ^ b) & (a ^ difference)) < 0) {
            return a < 0 ? Long.MIN_VALUE : Long.MAX_VALUE;
        }
        return difference;
    }

    /**
     * Multiplies two values, clamping to the {@code long} range instead of wrapping on overflow.
     *
     * @param a the first factor
     * @param b the second factor
     * @return {@code a * b}, or {@link Long#MIN_VALUE} or {@link Long#MAX_VALUE} if the exact
     *         product is outside the {@code long} range
     */
    @Contract(pure = true)
    private static long saturatingMultiply(final long a, final long b) {
        final long high = Math.multiplyHigh(a, b);
        final long low = a * b;
        if ((high == 0 && low >= 0) || (high == -1 && low < 0)) {
            return low;
        }
        return (a < 0) == (b < 0) ? Long.MAX_VALUE : Long.MIN_VALUE;
    }
}

package de.splatgames.aether.tui.core;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalLong;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FrameSchedulerTest {

    private static final long MS = 1_000_000L;
    @NotNull
    private static final Instant FIXED = Instant.parse("2026-01-02T03:04:05Z");
    @SuppressWarnings("UnnecessaryLambda")
    @NotNull
    private static final Function<Instant, Msg> MESSAGE = at -> new Msg() {
    };

    @NotNull
    private final long[] now = {0L};
    @NotNull
    private final List<Cmd.Tick> fired = new CopyOnWriteArrayList<>();
    @NotNull
    private final List<Instant> firedAt = new CopyOnWriteArrayList<>();
    @NotNull
    private final List<Throwable> failures = new CopyOnWriteArrayList<>();
    @Nullable
    private FrameScheduler scheduler;

    @NotNull
    private FrameScheduler fake() {
        this.scheduler = new FrameScheduler(() -> this.now[0], InstantSource.fixed(FIXED),
                (tick, at) -> {
                    this.fired.add(tick);
                    this.firedAt.add(at);
                },
                this.failures::add);
        return this.scheduler;
    }

    @AfterEach
    void closeScheduler() {
        if (this.scheduler != null) {
            this.scheduler.close();
        }
    }

    @NotNull
    private static Cmd.Tick tick(@Range(from = 0, to = Long.MAX_VALUE) final long millis) {
        return new Cmd.Tick(Duration.ofMillis(millis), false, MESSAGE);
    }

    @NotNull
    private static Cmd.Tick every(@Range(from = 1, to = Long.MAX_VALUE) final long millis) {
        return new Cmd.Tick(Duration.ofMillis(millis), true, MESSAGE);
    }

    @Test
    void constructorRejectsNull() {
        assertThrows(NullPointerException.class,
                () -> new FrameScheduler(null, InstantSource.system(), (t, a) -> { }, t -> { }));
        assertThrows(NullPointerException.class,
                () -> new FrameScheduler(System::nanoTime, null, (t, a) -> { }, t -> { }));
        assertThrows(NullPointerException.class,
                () -> new FrameScheduler(System::nanoTime, InstantSource.system(), null, t -> { }));
        assertThrows(NullPointerException.class,
                () -> new FrameScheduler(System::nanoTime, InstantSource.system(), (t, a) -> { }, null));
        NullPointerException e = assertThrows(NullPointerException.class, () -> fake().schedule(null));
        assertEquals("tick", e.getMessage());
    }

    @Test
    void idleHasNoNextDeadline() {
        FrameScheduler s = fake();
        assertEquals(OptionalLong.empty(), s.nanosUntilNext());
        assertEquals(List.of(), s.takeDue());
    }

    @Test
    void tickFiresAtDeadlineNotBefore() {
        FrameScheduler s = fake();
        this.now[0] = 7 * MS;
        Cmd.Tick t = tick(100);
        s.schedule(t);
        assertEquals(OptionalLong.of(100 * MS), s.nanosUntilNext());
        this.now[0] = 107 * MS - 1;
        assertEquals(List.of(), s.takeDue());
        assertEquals(OptionalLong.of(1), s.nanosUntilNext());
        this.now[0] = 107 * MS;
        assertEquals(List.of(t), s.takeDue());
        assertEquals(List.of(), s.takeDue());
        assertEquals(OptionalLong.empty(), s.nanosUntilNext());
    }

    @Test
    void zeroDelayDueImmediately() {
        FrameScheduler s = fake();
        this.now[0] = 5 * MS;
        Cmd.Tick t = tick(0);
        s.schedule(t);
        assertEquals(OptionalLong.of(0), s.nanosUntilNext());
        assertEquals(List.of(t), s.takeDue());
    }

    @Test
    void equalDeadlinesKeepScheduleOrder() {
        FrameScheduler s = fake();
        Cmd.Tick a = tick(50);
        Cmd.Tick b = tick(50);
        Cmd.Tick c = tick(50);
        s.schedule(a);
        s.schedule(b);
        s.schedule(c);
        this.now[0] = 50 * MS;
        List<Cmd.Tick> due = s.takeDue();
        assertEquals(3, due.size());
        assertSame(a, due.get(0));
        assertSame(b, due.get(1));
        assertSame(c, due.get(2));
    }

    @Test
    void dueReturnedInDeadlineOrder() {
        FrameScheduler s = fake();
        Cmd.Tick late = tick(30);
        Cmd.Tick early = tick(10);
        Cmd.Tick middle = tick(20);
        Cmd.Tick notYet = tick(40);
        s.schedule(late);
        s.schedule(early);
        s.schedule(middle);
        s.schedule(notYet);
        this.now[0] = 35 * MS;
        List<Cmd.Tick> due = s.takeDue();
        assertEquals(3, due.size());
        assertSame(early, due.get(0));
        assertSame(middle, due.get(1));
        assertSame(late, due.get(2));
        assertEquals(OptionalLong.of(5 * MS), s.nanosUntilNext());
    }

    @Test
    void everyAlignsToNextBoundary() {
        FrameScheduler s = fake();
        this.now[0] = 250 * MS;
        s.schedule(every(100));
        assertEquals(OptionalLong.of(50 * MS), s.nanosUntilNext());
        this.now[0] = 300 * MS - 1;
        assertEquals(List.of(), s.takeDue());
        this.now[0] = 300 * MS;
        assertEquals(1, s.takeDue().size());
    }

    @Test
    void everyOnBoundaryGoesToNextBoundary() {
        FrameScheduler s = fake();
        this.now[0] = 300 * MS;
        s.schedule(every(100));
        assertEquals(OptionalLong.of(100 * MS), s.nanosUntilNext());
        assertEquals(List.of(), s.takeDue());
        this.now[0] = 400 * MS;
        assertEquals(1, s.takeDue().size());
    }

    @Test
    void everyJustBeforeBoundaryUsesThatBoundary() {
        FrameScheduler s = fake();
        this.now[0] = 300 * MS - 1;
        s.schedule(every(100));
        assertEquals(OptionalLong.of(1), s.nanosUntilNext());
        this.now[0] = 300 * MS;
        assertEquals(1, s.takeDue().size());
    }

    @Test
    void everyAlignsToConstructionEpoch() {
        this.now[0] = 1_000 * MS + 17;
        FrameScheduler s = fake();
        this.now[0] = 1_000 * MS + 17 + 250 * MS;
        s.schedule(every(100));
        assertEquals(OptionalLong.of(50 * MS), s.nanosUntilNext());
    }

    @Test
    void backwardsClockNeverFiresEarly() {
        FrameScheduler s = fake();
        this.now[0] = 100 * MS;
        s.schedule(tick(10));
        s.schedule(every(10));
        this.now[0] = 50 * MS;
        assertEquals(List.of(), s.takeDue());
        assertEquals(OptionalLong.of(60 * MS), s.nanosUntilNext());
        this.now[0] = -5_000 * MS;
        assertEquals(List.of(), s.takeDue());
        this.now[0] = 110 * MS;
        assertEquals(2, s.takeDue().size());
    }

    @Test
    void hugeDelayClampedWithoutOverflow() {
        FrameScheduler s = fake();
        this.now[0] = 3;
        s.schedule(new Cmd.Tick(Duration.ofDays(1_000_000), false, MESSAGE));
        s.schedule(new Cmd.Tick(Duration.ofSeconds(Long.MAX_VALUE, 999_999_999), true, MESSAGE));
        // The aligned tick is due at the first multiple of 2^62, 3 ns before the other one.
        assertEquals(OptionalLong.of(FrameScheduler.MAX_DELAY_NANOS - 3), s.nanosUntilNext());
        this.now[0] = FrameScheduler.MAX_DELAY_NANOS - 1;
        assertEquals(List.of(), s.takeDue());
        this.now[0] = Long.MAX_VALUE;
        assertEquals(2, s.takeDue().size());
    }

    @Test
    void hugeDelayWithClockNearLongMaxValue() {
        this.now[0] = Long.MAX_VALUE - 10;
        FrameScheduler s = fake();
        this.now[0] = Long.MAX_VALUE - 5;
        s.schedule(new Cmd.Tick(Duration.ofDays(1_000_000), false, MESSAGE));
        assertEquals(OptionalLong.of(FrameScheduler.MAX_DELAY_NANOS), s.nanosUntilNext());
        // The clock wraps past Long.MAX_VALUE: elapsed time is 20 ns, nothing is due.
        this.now[0] = Long.MIN_VALUE + 9;
        assertEquals(List.of(), s.takeDue());
        assertEquals(OptionalLong.of(FrameScheduler.MAX_DELAY_NANOS + 5 - 20), s.nanosUntilNext());
        Cmd.Tick soon = tick(1);
        s.schedule(soon);
        this.now[0] = Long.MIN_VALUE + 9 + MS;
        assertEquals(List.of(soon), s.takeDue());
    }

    @Test
    void hugeElapsedSaturatesInsteadOfWrapping() {
        FrameScheduler s = fake();
        this.now[0] = Long.MAX_VALUE - 1;
        s.schedule(new Cmd.Tick(Duration.ofDays(1_000_000), false, MESSAGE));
        s.schedule(new Cmd.Tick(Duration.ofNanos(1), true, MESSAGE));
        assertEquals(List.of(), s.takeDue());
        this.now[0] = Long.MAX_VALUE;
        assertEquals(2, s.takeDue().size());
    }

    @Test
    void nanosUntilNextIsZeroWhenOverdue() {
        FrameScheduler s = fake();
        s.schedule(tick(10));
        this.now[0] = 500 * MS;
        assertEquals(OptionalLong.of(0), s.nanosUntilNext());
    }

    @Test
    void scheduleAfterCloseIgnored() {
        FrameScheduler s = fake();
        s.close();
        s.schedule(tick(0));
        assertEquals(OptionalLong.empty(), s.nanosUntilNext());
        assertEquals(List.of(), s.takeDue());
    }

    @Test
    void closeDropsPending() {
        FrameScheduler s = fake();
        s.schedule(tick(0));
        s.schedule(tick(10));
        s.close();
        this.now[0] = 100 * MS;
        assertEquals(List.of(), s.takeDue());
        assertEquals(OptionalLong.empty(), s.nanosUntilNext());
    }

    @Test
    void closeIdempotent() {
        FrameScheduler s = fake();
        s.start();
        s.close();
        s.close();
        assertEquals(List.of(), this.failures);
    }

    @Test
    void closeBeforeStart() {
        FrameScheduler s = fake();
        s.close();
        assertEquals(List.of(), this.fired);
    }

    @Test
    void startTwiceThrows() {
        FrameScheduler s = fake();
        s.start();
        IllegalStateException e = assertThrows(IllegalStateException.class, s::start);
        assertEquals("frame scheduler already started", e.getMessage());
    }

    @Test
    void startAfterCloseThrows() {
        FrameScheduler s = fake();
        s.close();
        IllegalStateException e = assertThrows(IllegalStateException.class, s::start);
        assertEquals("frame scheduler is closed", e.getMessage());
    }

    @Test
    void threadedFiresViaCallbackWithInstant() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(2);
        AtomicReference<Thread> callbackThread = new AtomicReference<>();
        this.scheduler = new FrameScheduler(System::nanoTime, InstantSource.fixed(FIXED),
                (tick, at) -> {
                    this.fired.add(tick);
                    this.firedAt.add(at);
                    callbackThread.set(Thread.currentThread());
                    latch.countDown();
                },
                this.failures::add);
        Cmd.Tick first = tick(0);
        Cmd.Tick second = tick(5);
        this.scheduler.schedule(first);
        this.scheduler.schedule(second);
        this.scheduler.start();
        assertTrue(latch.await(2, TimeUnit.MINUTES));
        assertEquals(List.of(first, second), this.fired);
        assertEquals(List.of(FIXED, FIXED), this.firedAt);
        assertEquals("aether-frame-scheduler", callbackThread.get().getName());
        assertTrue(callbackThread.get().isVirtual());
        assertEquals(List.of(), this.failures);
    }

    @Test
    void threadedScheduleWakesIdleThread() throws InterruptedException {
        List<Thread> callbackThreads = new CopyOnWriteArrayList<>();
        CountDownLatch first = new CountDownLatch(1);
        CountDownLatch second = new CountDownLatch(2);
        this.scheduler = new FrameScheduler(System::nanoTime, InstantSource.system(),
                (tick, at) -> {
                    callbackThreads.add(Thread.currentThread());
                    first.countDown();
                    second.countDown();
                },
                this.failures::add);
        this.scheduler.schedule(tick(0));
        this.scheduler.start();
        assertTrue(first.await(2, TimeUnit.MINUTES));
        Thread worker = callbackThreads.getFirst();
        // WAITING, not TIMED_WAITING: with nothing pending the thread waits without a timeout.
        awaitState(worker, Thread.State.WAITING);
        this.scheduler.schedule(tick(0));
        assertTrue(second.await(2, TimeUnit.MINUTES));
        assertSame(worker, callbackThreads.get(1));
        assertEquals(List.of(), this.failures);
    }

    @Test
    void threadedCloseJoinsThread() throws InterruptedException {
        AtomicReference<Thread> callbackThread = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        this.scheduler = new FrameScheduler(System::nanoTime, InstantSource.system(),
                (tick, at) -> {
                    callbackThread.set(Thread.currentThread());
                    latch.countDown();
                },
                this.failures::add);
        this.scheduler.schedule(tick(0));
        this.scheduler.schedule(new Cmd.Tick(Duration.ofDays(1), false, MESSAGE));
        this.scheduler.start();
        assertTrue(latch.await(2, TimeUnit.MINUTES));
        awaitState(callbackThread.get(), Thread.State.TIMED_WAITING);
        this.scheduler.close();
        assertFalse(callbackThread.get().isAlive());
        assertEquals(List.of(), this.failures);
    }

    @Test
    void threadedNoFireAfterClose() throws InterruptedException {
        List<Cmd.Tick> calls = new CopyOnWriteArrayList<>();
        AtomicReference<Thread> callbackThread = new AtomicReference<>();
        CountDownLatch latch = new CountDownLatch(1);
        this.scheduler = new FrameScheduler(System::nanoTime, InstantSource.system(),
                (tick, at) -> {
                    calls.add(tick);
                    callbackThread.set(Thread.currentThread());
                    latch.countDown();
                },
                this.failures::add);
        this.scheduler.schedule(tick(0));
        this.scheduler.start();
        assertTrue(latch.await(2, TimeUnit.MINUTES));
        this.scheduler.schedule(tick(1));
        this.scheduler.schedule(every(1));
        this.scheduler.close();
        int afterClose = calls.size();
        assertFalse(callbackThread.get().isAlive());
        this.scheduler.schedule(tick(0));
        assertEquals(afterClose, calls.size());
        assertEquals(OptionalLong.empty(), this.scheduler.nanosUntilNext());
    }

    @Test
    void threadedCallbackFailureReportedToOnFailure() throws InterruptedException {
        IllegalStateException boom = new IllegalStateException("boom");
        CountDownLatch reported = new CountDownLatch(1);
        List<Throwable> seen = new ArrayList<>();
        this.scheduler = new FrameScheduler(System::nanoTime, InstantSource.system(),
                (tick, at) -> {
                    throw boom;
                },
                failure -> {
                    seen.add(failure);
                    reported.countDown();
                });
        this.scheduler.schedule(tick(0));
        this.scheduler.start();
        assertTrue(reported.await(2, TimeUnit.MINUTES));
        assertEquals(List.of(boom), seen);
    }

    private static void awaitState(@NotNull final Thread thread, @NotNull final Thread.State state) {
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(2);
        while (thread.getState() != state) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("thread state is " + thread.getState() + ", expected " + state);
            }
            Thread.onSpinWait();
        }
    }
}

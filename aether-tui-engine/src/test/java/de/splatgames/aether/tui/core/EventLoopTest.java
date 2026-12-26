package de.splatgames.aether.tui.core;

import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Position;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.TerminalSize;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.channels.ClosedChannelException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventLoopTest {

    @NotNull
    private static final Duration WAIT = Duration.ofMinutes(2);
    @NotNull
    private static final Instant FIXED = Instant.parse("2026-03-04T05:06:07Z");
    @NotNull
    private static final String ENTER = "\u001B[?1049h\u001B[?2004h\u001B[?25l";
    @NotNull
    private static final String LEAVE =
            "\u001B[?1003l\u001B[?1002l\u001B[?1000l\u001B[?1006l\u001B[?2004l\u001B[0m\u001B[?1049l\u001B[?25h";
    @NotNull
    private static final String BLANK_FULL_FRAME = "\u001B[?25l\u001B[0m\u001B[2J";
    @NotNull
    private static final String ERASE_DISPLAY = "\u001B[2J";
    @NotNull
    private static final Msg.Input INITIAL = new Msg.Input(new ResizeEvent(80, 24));

    private record QuitMsg() implements Msg {
    }

    private record Ping(int number) implements Msg {
    }

    private record Result(@Nullable Object value) implements Msg {
    }

    private record Ticked(@NotNull Instant at) implements Msg {
    }

    @NotNull
    private final FakeTerminal terminal = new FakeTerminal(new TerminalSize(24, 80));
    @NotNull
    private final List<Session> sessions = new ArrayList<>();

    @AfterEach
    void stopSessions() throws InterruptedException {
        for (Session session : this.sessions) {
            session.loop.close();
            assertTrue(session.thread.join(WAIT), "session did not end");
        }
    }

    @NotNull
    private EventLoop.Builder builder(@NotNull final FakeTerminal target) {
        return EventLoop.builder(target)
                .pollInterval(Duration.ofMillis(10))
                .escapeTimeout(Duration.ofMillis(20));
    }

    @NotNull
    private EventLoop.Builder builder() {
        return builder(this.terminal);
    }

    @NotNull
    private String output() {
        return new String(this.terminal.output(), StandardCharsets.ISO_8859_1);
    }

    @Range(from = 0, to = Integer.MAX_VALUE)
    private static int occurrences(@NotNull final String text,
                                                                           @NotNull final String part) {
        int count = 0;
        for (int i = text.indexOf(part); i >= 0; i = text.indexOf(part, i + 1)) {
            count++;
        }
        return count;
    }

    private static void await(@NotNull final BooleanSupplier condition, @NotNull final String description) {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("timed out waiting for " + description);
            }
            Thread.onSpinWait();
        }
    }

    /** Whether a platform thread of this name is alive; a virtual thread is never found. */
    private static boolean threadAlive(@NotNull final String name) {
        return Thread.getAllStackTraces().keySet().stream()
                .anyMatch(thread -> thread.getName().equals(name) && thread.isAlive());
    }

    private static final class Recorder implements Program {
        @NotNull
        final BlockingQueue<Msg> inbox = new LinkedBlockingQueue<>();
        @NotNull
        final List<Msg> messages = new CopyOnWriteArrayList<>();
        @NotNull
        final List<Thread> updateThreads = new CopyOnWriteArrayList<>();
        @NotNull
        final AtomicInteger inits = new AtomicInteger();
        @NotNull
        final AtomicInteger renders = new AtomicInteger();
        @NotNull
        final List<String> renderSizes = new CopyOnWriteArrayList<>();
        @NotNull
        volatile Supplier<Cmd> onInit = Cmd::none;
        @NotNull
        volatile Function<Msg, Cmd> onUpdate = msg -> msg instanceof QuitMsg ? Cmd.quit() : Cmd.none();
        @NotNull
        volatile Consumer<ScreenBuffer> onRender = screen -> { };

        @Override
        @Nullable
        public Cmd init() {
            this.inits.incrementAndGet();
            return this.onInit.get();
        }

        @Override
        @Nullable
        public Cmd update(@NotNull final Msg msg) {
            this.updateThreads.add(Thread.currentThread());
            this.messages.add(msg);
            this.inbox.add(msg);
            return this.onUpdate.apply(msg);
        }

        @Override
        public void render(@NotNull final ScreenBuffer screen) {
            this.renderSizes.add(screen.width() + "x" + screen.height());
            this.onRender.accept(screen);
            this.renders.incrementAndGet();
        }

        @NotNull
        Msg next() throws InterruptedException {
            Msg msg = this.inbox.poll(WAIT.toMillis(), TimeUnit.MILLISECONDS);
            assertNotNull(msg, "no message arrived");
            return msg;
        }

        @NotNull
        Msg awaitMatching(@NotNull final Function<Msg, Boolean> predicate) throws InterruptedException {
            while (true) {
                Msg msg = next();
                if (predicate.apply(msg)) {
                    return msg;
                }
            }
        }
    }

    private final class Session {
        @NotNull
        final EventLoop loop;
        @NotNull
        final Thread thread;
        @NotNull
        final AtomicReference<Throwable> thrown = new AtomicReference<>();
        @NotNull
        final AtomicBoolean interruptedAfterRun = new AtomicBoolean();

        Session(@NotNull final EventLoop loop, @NotNull final Program program) {
            this.loop = loop;
            this.thread = Thread.ofPlatform().name("test-session").unstarted(() -> {
                try {
                    loop.run(program);
                } catch (Throwable t) {
                    this.thrown.set(t);
                } finally {
                    this.interruptedAfterRun.set(Thread.currentThread().isInterrupted());
                }
            });
            sessions.add(this);
            this.thread.start();
        }

        @Nullable
        Throwable end() throws InterruptedException {
            assertTrue(this.thread.join(WAIT), "run did not return");
            return this.thrown.get();
        }

        void endNormally() throws InterruptedException {
            Throwable failure = end();
            if (failure != null) {
                throw new AssertionError("run threw", failure);
            }
        }
    }

    @NotNull
    private Session start(@NotNull final EventLoop loop, @NotNull final Program program) {
        return new Session(loop, program);
    }

    @NotNull
    private Session start(@NotNull final Program program) {
        return start(builder().build(), program);
    }

    // ---------------------------------------------------------------- builder

    @Test
    void builderRejectsNullTerminal() {
        NullPointerException e = assertThrows(NullPointerException.class, () -> EventLoop.builder(null));
        assertEquals("terminal", e.getMessage());
    }

    @Test
    void builderRejectsNulls() {
        EventLoop.Builder builder = EventLoop.builder(this.terminal);
        assertEquals("theme", assertThrows(NullPointerException.class, () -> builder.theme(null)).getMessage());
        assertEquals("timeout",
                assertThrows(NullPointerException.class, () -> builder.escapeTimeout(null)).getMessage());
        assertEquals("interval",
                assertThrows(NullPointerException.class, () -> builder.pollInterval(null)).getMessage());
        assertEquals("nanoClock", assertThrows(NullPointerException.class,
                () -> builder.clocks(null, InstantSource.system())).getMessage());
        assertEquals("instantSource", assertThrows(NullPointerException.class,
                () -> builder.clocks(System::nanoTime, null)).getMessage());
    }

    @Test
    void builderBuildsIndependentLoops() throws InterruptedException {
        EventLoop.Builder builder = builder();
        EventLoop first = builder.build();
        EventLoop second = builder.build();
        first.close();
        assertFalse(first.post(new Ping(1)));
        assertTrue(second.post(new Ping(2)));
        Recorder program = new Recorder();
        program.onUpdate = msg -> msg instanceof Ping ? Cmd.quit() : Cmd.none();
        start(second, program).endNormally();
        assertEquals(List.of(INITIAL, new Ping(2)), program.messages);
    }

    @Test
    void pollIntervalBounds() {
        EventLoop.Builder builder = EventLoop.builder(this.terminal);
        assertSame(builder, builder.pollInterval(Duration.ofNanos(1)));
        assertSame(builder, builder.pollInterval(EventLoop.MAX_POLL_INTERVAL));
        assertThrows(IllegalArgumentException.class, () -> builder.pollInterval(Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> builder.pollInterval(Duration.ofMillis(-1)));
        assertThrows(IllegalArgumentException.class, () -> builder.pollInterval(Duration.ofSeconds(1).plusNanos(1)));
        assertEquals(Duration.ofMillis(100), EventLoop.DEFAULT_POLL_INTERVAL);
        assertEquals(Duration.ofSeconds(1), EventLoop.MAX_POLL_INTERVAL);
    }

    @Test
    void escapeTimeoutBounds() {
        EventLoop.Builder builder = EventLoop.builder(this.terminal);
        assertSame(builder, builder.escapeTimeout(Duration.ZERO));
        assertSame(builder, builder.escapeTimeout(Duration.ofNanos(Long.MAX_VALUE)));
        assertThrows(IllegalArgumentException.class, () -> builder.escapeTimeout(Duration.ofNanos(-1)));
        assertThrows(IllegalArgumentException.class, () -> builder.escapeTimeout(Duration.ofSeconds(Long.MAX_VALUE)));
    }

    // ---------------------------------------------------------------- lifecycle

    @Test
    void initialResizeIsFirstMessage() throws InterruptedException {
        EventLoop loop = builder().build();
        assertTrue(loop.post(new Ping(1)));
        assertTrue(loop.post(new Ping(2)));
        Recorder program = new Recorder();
        program.onInit = () -> {
            assertEquals(List.of(), program.messages);
            return Cmd.none();
        };
        program.onUpdate = msg -> msg.equals(new Ping(2)) ? Cmd.quit() : Cmd.none();
        start(loop, program).endNormally();
        assertEquals(1, program.inits.get());
        assertEquals(List.of(INITIAL, new Ping(1), new Ping(2)), program.messages);
    }

    @Test
    void quitRestoresTerminalAndReturns() throws InterruptedException {
        Recorder program = new Recorder();
        program.onUpdate = msg -> Cmd.quit();
        Session session = start(program);
        session.endNormally();
        assertEquals(ENTER + LEAVE, output());
        assertEquals(1, this.terminal.rawOpenCount());
        assertEquals(1, this.terminal.rawCloseCount());
        assertEquals(0, program.renders.get());
        assertFalse(threadAlive("aether-input-reader"));
    }

    @Test
    void runTwiceThrows() throws InterruptedException {
        EventLoop loop = builder().build();
        Recorder program = new Recorder();
        Session session = start(loop, program);
        program.next();
        IllegalStateException whileRunning = assertThrows(IllegalStateException.class, () -> loop.run(program));
        assertEquals("an EventLoop runs only once", whileRunning.getMessage());
        loop.post(new QuitMsg());
        session.endNormally();
        IllegalStateException afterwards = assertThrows(IllegalStateException.class, () -> loop.run(program));
        assertEquals("an EventLoop runs only once", afterwards.getMessage());
        assertEquals(1, this.terminal.rawOpenCount());
    }

    @Test
    void runRejectsNullProgram() {
        EventLoop loop = builder().build();
        assertEquals("program", assertThrows(NullPointerException.class, () -> loop.run(null)).getMessage());
        assertTrue(loop.post(new Ping(1)));
    }

    @Test
    void runAfterCloseThrows() {
        EventLoop loop = builder().build();
        loop.close();
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> loop.run(new Recorder()));
        assertEquals("event loop is closed", e.getMessage());
        assertEquals(0, this.terminal.rawOpenCount());
        assertEquals(0, this.terminal.writeCount());
    }

    @Test
    void closeIdempotentBeforeRun() {
        EventLoop loop = builder().build();
        loop.close();
        loop.close();
        assertFalse(loop.post(new Ping(1)));
        assertEquals(0, this.terminal.writeCount());
    }

    @Test
    void closeFromOtherThreadWaitsForTeardown() throws InterruptedException {
        EventLoop loop = builder().build();
        Recorder program = new Recorder();
        Session session = start(loop, program);
        program.next();
        await(() -> program.renders.get() == 1, "first render");
        loop.close();
        assertEquals(1, this.terminal.rawCloseCount());
        assertTrue(output().endsWith(LEAVE));
        assertFalse(threadAlive("aether-input-reader"));
        loop.close();
        assertEquals(1, this.terminal.rawCloseCount());
        session.endNormally();
        assertFalse(loop.post(new Ping(1)));
    }

    @Test
    void closeFromUpdateDoesNotDeadlock() throws InterruptedException {
        EventLoop loop = builder().build();
        Recorder program = new Recorder();
        program.onUpdate = msg -> {
            if (msg instanceof Ping) {
                loop.close();
                assertFalse(loop.post(new Ping(99)));
            }
            return Cmd.none();
        };
        Session session = start(loop, program);
        program.next();
        loop.post(new Ping(1));
        session.endNormally();
        assertEquals(List.of(INITIAL, new Ping(1)), program.messages);
        assertTrue(output().endsWith(LEAVE));
    }

    @Test
    void closeFromWorkerDoesNotDeadlock() throws InterruptedException {
        EventLoop loop = builder().build();
        AtomicReference<Thread> worker = new AtomicReference<>();
        CountDownLatch closed = new CountDownLatch(1);
        Recorder program = new Recorder();
        program.onInit = () -> Cmd.run(() -> {
            worker.set(Thread.currentThread());
            loop.close();
            closed.countDown();
            return "closed";
        }, Result::new, Result::new);
        Session session = start(loop, program);
        session.endNormally();
        assertTrue(closed.await(WAIT.toMillis(), TimeUnit.MILLISECONDS));
        assertTrue(worker.get().join(WAIT));
        assertEquals(1, this.terminal.rawCloseCount());
    }

    @Test
    void interruptedCallerStopsLoopAndKeepsInterruptStatus() throws InterruptedException {
        Recorder program = new Recorder();
        Session session = start(program);
        program.next();
        await(() -> program.renders.get() == 1, "first render");
        session.thread.interrupt();
        session.endNormally();
        assertTrue(session.interruptedAfterRun.get());
        assertEquals(1, this.terminal.rawCloseCount());
        assertTrue(output().endsWith(LEAVE));
    }

    @Test
    void interruptStatusOnEntryStopsLoop() throws InterruptedException {
        EventLoop loop = builder().build();
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        AtomicBoolean interruptedAfter = new AtomicBoolean();
        Thread caller = Thread.ofPlatform().start(() -> {
            Thread.currentThread().interrupt();
            try {
                loop.run(new Recorder());
            } catch (Throwable t) {
                thrown.set(t);
            }
            interruptedAfter.set(Thread.currentThread().isInterrupted());
        });
        assertTrue(caller.join(WAIT));
        assertNull(thrown.get());
        assertTrue(interruptedAfter.get());
        assertEquals(this.terminal.rawOpenCount(), this.terminal.rawCloseCount());
        assertFalse(loop.post(new Ping(1)));
    }

    @Test
    void postAfterStopReturnsFalse() throws InterruptedException {
        EventLoop loop = builder().build();
        Recorder program = new Recorder();
        program.onUpdate = msg -> Cmd.quit();
        start(loop, program).endNormally();
        assertFalse(loop.post(new Ping(1)));
    }

    @Test
    void postNullThrows() throws InterruptedException {
        EventLoop loop = builder().build();
        assertEquals("msg", assertThrows(NullPointerException.class, () -> loop.post(null)).getMessage());
        Recorder program = new Recorder();
        program.onUpdate = msg -> {
            assertThrows(NullPointerException.class, () -> loop.post(null));
            return Cmd.quit();
        };
        start(loop, program).endNormally();
        assertEquals("msg", assertThrows(NullPointerException.class, () -> loop.post(null)).getMessage());
        EventLoop closed = builder().build();
        closed.close();
        assertThrows(NullPointerException.class, () -> closed.post(null));
    }

    @Test
    void postFromOtherThreadDelivered() throws InterruptedException {
        EventLoop loop = builder().build();
        Recorder program = new Recorder();
        Session session = start(loop, program);
        program.next();
        Thread poster = Thread.ofVirtual().start(() -> {
            for (int i = 0; i < 50; i++) {
                assertTrue(loop.post(new Ping(i)));
            }
            loop.post(new QuitMsg());
        });
        assertTrue(poster.join(WAIT));
        session.endNormally();
        List<Msg> expected = new ArrayList<>();
        expected.add(INITIAL);
        for (int i = 0; i < 50; i++) {
            expected.add(new Ping(i));
        }
        expected.add(new QuitMsg());
        assertEquals(expected, program.messages);
    }

    @Test
    void endOfInputEndsNormally() throws InterruptedException {
        Recorder program = new Recorder();
        Session session = start(program);
        program.next();
        this.terminal.queueEndOfInput();
        session.endNormally();
        assertTrue(output().endsWith(LEAVE));
        assertEquals(1, this.terminal.rawCloseCount());
    }

    // ---------------------------------------------------------------- failures

    @Test
    void enterRawModeFailureWritesNothing() throws InterruptedException {
        IllegalStateException failure = new IllegalStateException("a raw mode handle is open");
        this.terminal.failRawMode(failure);
        Recorder program = new Recorder();
        Session session = start(program);
        assertSame(failure, session.end());
        assertEquals(0, this.terminal.writeCount());
        assertEquals(0, this.terminal.sizeQueries());
        assertEquals(0, program.inits.get());
        assertEquals(0, this.terminal.readTimeouts().size());
        assertFalse(threadAlive("aether-input-reader"));
    }

    @Test
    void enterRawModeIOExceptionRethrown() throws InterruptedException {
        IOException failure = new IOException("tcsetattr failed");
        this.terminal.failRawMode(failure);
        Session session = start(new Recorder());
        assertSame(failure, session.end());
        assertEquals(0, this.terminal.writeCount());
    }

    @Test
    void updateExceptionRestoresAndRethrowsSameInstance() throws InterruptedException {
        IllegalArgumentException failure = new IllegalArgumentException("bad state");
        Recorder program = new Recorder();
        program.onUpdate = msg -> {
            throw failure;
        };
        Session session = start(program);
        assertSame(failure, session.end());
        assertEquals(ENTER + LEAVE, output());
        assertEquals(1, this.terminal.rawCloseCount());
        assertEquals(0, failure.getSuppressed().length);
    }

    @Test
    void renderExceptionRestoresAndRethrows() throws InterruptedException {
        UnsupportedOperationException failure = new UnsupportedOperationException("render");
        Recorder program = new Recorder();
        program.onRender = screen -> {
            throw failure;
        };
        Session session = start(program);
        assertSame(failure, session.end());
        assertEquals(ENTER + LEAVE, output());
        assertEquals(1, this.terminal.rawCloseCount());
    }

    @Test
    void initExceptionRestoresAndRethrows() throws InterruptedException {
        IllegalStateException failure = new IllegalStateException("init");
        Recorder program = new Recorder();
        program.onInit = () -> {
            throw failure;
        };
        Session session = start(program);
        assertSame(failure, session.end());
        assertEquals(ENTER + LEAVE, output());
        assertEquals(List.of(), program.messages);
    }

    @Test
    void updateReturningNullFails() throws InterruptedException {
        Recorder program = new Recorder();
        program.onUpdate = msg -> null;
        Session session = start(program);
        NullPointerException e = assertInstanceOf(NullPointerException.class, session.end());
        assertEquals("update returned null", e.getMessage());
        assertEquals(ENTER + LEAVE, output());
        assertEquals(1, this.terminal.rawCloseCount());
    }

    @Test
    void initReturningNullFails() throws InterruptedException {
        Recorder program = new Recorder();
        program.onInit = () -> null;
        Session session = start(program);
        NullPointerException e = assertInstanceOf(NullPointerException.class, session.end());
        assertEquals("init returned null", e.getMessage());
        assertEquals(ENTER + LEAVE, output());
    }

    @Test
    void writeFailureRethrowsIOExceptionWithSuppressedTeardown() throws InterruptedException {
        IOException failure = new IOException("write failed");
        UncheckedIOException restoreFailure = new UncheckedIOException(new IOException("tcsetattr failed"));
        this.terminal.failWrite(2, failure);
        this.terminal.failRawClose(restoreFailure);
        Session session = start(new Recorder());
        assertSame(failure, session.end());
        assertEquals(List.of(restoreFailure), List.of(failure.getSuppressed()));
        assertEquals(3, this.terminal.writeCount());
        assertEquals(ENTER + LEAVE, output());
        assertEquals(1, this.terminal.rawCloseCount());
    }

    @Test
    void teardownFailureThrownWithoutPrimary() throws InterruptedException {
        IOException leaveFailure = new IOException("leave failed");
        UncheckedIOException restoreFailure = new UncheckedIOException(new IOException("tcsetattr failed"));
        this.terminal.failWrite(2, leaveFailure);
        this.terminal.failRawClose(restoreFailure);
        Recorder program = new Recorder();
        program.onUpdate = msg -> Cmd.quit();
        Session session = start(program);
        assertSame(leaveFailure, session.end());
        assertEquals(List.of(restoreFailure), List.of(leaveFailure.getSuppressed()));
    }

    @Test
    void setupWriteFailureStillClosesRawMode() throws InterruptedException {
        IOException failure = new IOException("enter failed");
        IOException leaveFailure = new IOException("leave failed");
        this.terminal.failWrite(1, failure);
        this.terminal.failWrite(2, leaveFailure);
        Recorder program = new Recorder();
        Session session = start(program);
        assertSame(failure, session.end());
        assertEquals(List.of(leaveFailure), List.of(failure.getSuppressed()));
        assertEquals(2, this.terminal.writeCount());
        assertEquals(1, this.terminal.rawCloseCount());
        assertEquals(0, program.inits.get());
        assertFalse(threadAlive("aether-input-reader"));
    }

    @Test
    void readerFailureRethrown() throws InterruptedException {
        Recorder program = new Recorder();
        Session session = start(program);
        program.next();
        // Rendered is not yet written: the armed failure has to meet the teardown's write.
        await(() -> this.terminal.writeCount() == 2, "first frame written");
        IllegalStateException failure = new IllegalStateException("terminal is closed");
        ClosedChannelException leaveFailure = new ClosedChannelException();
        this.terminal.failWrite(1, leaveFailure);
        this.terminal.failSize(failure);
        assertSame(failure, session.end());
        assertEquals(List.of(leaveFailure), List.of(failure.getSuppressed()));
        assertEquals(1, this.terminal.rawCloseCount());
        assertFalse(threadAlive("aether-input-reader"));
    }

    @Test
    void readerIOExceptionRethrown() throws InterruptedException {
        Recorder program = new Recorder();
        Session session = start(program);
        program.next();
        IOException failure = new IOException("read failed");
        this.terminal.failRead(failure);
        assertSame(failure, session.end());
        assertTrue(output().endsWith(LEAVE));
    }

    @Test
    void readerFailureAfterStopRequestIsRethrownViaLateFailures() throws InterruptedException {
        IOException failure = new IOException("read failed after stop was requested");
        Recorder program = new Recorder();
        program.onUpdate = msg -> msg instanceof Ping ? Cmd.quit() : Cmd.none();
        Session session = start(program);
        program.next();
        await(() -> this.terminal.writeCount() == 2, "first frame written");
        // Gate the teardown's leaveSession write so `stopRequested` is set and the reader is still
        // running (its own requestStop() has not been called yet) when the read is armed to fail.
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch writing = this.terminal.blockNextWrite(release);
        session.loop.post(new Ping(1));
        assertTrue(writing.await(WAIT.toMillis(), TimeUnit.MILLISECONDS),
                "teardown did not reach the leaveSession write");
        this.terminal.failRead(failure);
        // The reader keeps polling on its own thread and, once it reads again, reports the
        // failure while stopRequested is already true; the offer is rejected and the failure goes
        // through the lateFailures path instead of the normal queue handling.
        await(() -> !threadAlive("aether-input-reader"), "reader thread to end from the armed failure");
        release.countDown();
        assertSame(failure, session.end());
        assertTrue(output().endsWith(LEAVE));
    }

    @Test
    void sizeFailureAtStartRethrown() throws InterruptedException {
        IllegalStateException failure = new IllegalStateException("terminal is closed");
        this.terminal.failSize(failure);
        Recorder program = new Recorder();
        Session session = start(program);
        assertSame(failure, session.end());
        assertEquals(ENTER + LEAVE, output());
        assertEquals(1, this.terminal.rawCloseCount());
        assertEquals(0, program.inits.get());
        assertEquals(0, this.terminal.readTimeouts().size());
    }

    @SuppressWarnings("ReferenceEquality")
    @Test
    void failureStillQueuedWhenTheLoopStopsIsCollectedDuringTeardown() throws InterruptedException {
        AssertionError first = new AssertionError("first worker failure");
        AssertionError second = new AssertionError("second worker failure");
        CountDownLatch release = new CountDownLatch(1);
        BlockingQueue<Thread> workers = new LinkedBlockingQueue<>();
        Recorder program = new Recorder();
        // Both workers are started on the loop thread while it still processes init, before it
        // ever calls queue.take(); blocking the initial render right after lets both workers fail
        // and enqueue their own Failure signal before the loop drains either of them, so one is
        // still sitting in the queue, behind the other, when the loop observes the first and stops.
        program.onInit = () -> {
            this.terminal.blockNextWrite(release);
            return Cmd.batch(
                    Cmd.run(() -> {
                        workers.add(Thread.currentThread());
                        throw first;
                    }, Result::new, Result::new),
                    Cmd.run(() -> {
                        workers.add(Thread.currentThread());
                        throw second;
                    }, Result::new, Result::new));
        };
        Session session = start(program);
        // A worker that has ended has enqueued its failure. Workers are virtual threads, which
        // Thread.getAllStackTraces() never lists, so the test waits for the threads themselves.
        for (int i = 0; i < 2; i++) {
            Thread worker = workers.poll(WAIT.toMillis(), TimeUnit.MILLISECONDS);
            assertNotNull(worker, "a worker did not start");
            assertTrue(worker.join(WAIT), "a worker did not end");
        }
        release.countDown();
        Throwable thrown = session.end();
        assertTrue(thrown == first || thrown == second, "run rethrows one of the two worker failures");
        Throwable other = thrown == first ? second : first;
        assertEquals(List.of(other), List.of(thrown.getSuppressed()));
        assertTrue(output().endsWith(LEAVE), output());
    }

    // ---------------------------------------------------------------- input and rendering

    @Test
    void keyBytesArriveAsInputMessage() throws InterruptedException {
        Recorder program = new Recorder();
        Session session = start(program);
        assertEquals(INITIAL, program.next());
        this.terminal.queueInput(new byte[] {'a'});
        assertEquals(new Msg.Input(new KeyEvent.CharKey('a', Modifiers.NONE)), program.next());
        Thread updateThread = program.updateThreads.getLast();
        assertEquals("aether-event-loop", updateThread.getName());
        assertTrue(updateThread.isVirtual());
        session.loop.post(new QuitMsg());
        session.endNormally();
        assertEquals(1, program.updateThreads.stream().distinct().count());
    }

    @Test
    void ctrlCIsDeliveredNotQuit() throws InterruptedException {
        Recorder program = new Recorder();
        Session session = start(program);
        program.next();
        this.terminal.queueInput(new byte[] {0x03});
        assertEquals(new Msg.Input(new KeyEvent.CharKey('c', Modifiers.CONTROL)), program.next());
        assertTrue(session.loop.post(new Ping(1)));
        assertEquals(new Ping(1), program.next());
        session.loop.post(new QuitMsg());
        session.endNormally();
    }

    @Test
    void loneEscapeDeliveredAfterTimeout() throws InterruptedException {
        Recorder program = new Recorder();
        Session session = start(program);
        program.next();
        this.terminal.queueInput(new byte[] {0x1B});
        assertEquals(new Msg.Input(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.NONE)),
                program.next());
        session.loop.post(new QuitMsg());
        session.endNormally();
    }

    @Test
    void resizePollTriggersFullRepaint() throws InterruptedException {
        Recorder program = new Recorder();
        program.onRender = screen -> screen.putString(0, 0, "hello", Style.DEFAULT);
        Session session = start(program);
        program.next();
        await(() -> this.terminal.writeCount() == 2, "first frame written");
        int mark = output().length();
        this.terminal.setSize(new TerminalSize(10, 40));
        assertEquals(new Msg.Input(new ResizeEvent(40, 10)), program.next());
        await(() -> this.terminal.writeCount() == 3, "repaint written");
        assertEquals(List.of("80x24", "40x10"), program.renderSizes);
        String repaint = output().substring(mark);
        assertTrue(repaint.startsWith("\u001B[?25l\u001B[0m" + ERASE_DISPLAY), repaint);
        assertTrue(repaint.contains("hello"));
        session.loop.post(new QuitMsg());
        session.endNormally();
    }

    @Test
    void postedResizeDoesNotChangeBuffer() throws InterruptedException {
        AtomicInteger counter = new AtomicInteger();
        Recorder program = new Recorder();
        program.onRender = screen -> screen.putString(0, 0, "n" + counter.incrementAndGet(), Style.DEFAULT);
        Session session = start(program);
        program.next();
        await(() -> this.terminal.writeCount() == 2, "first frame written");
        int mark = output().length();
        Msg.Input posted = new Msg.Input(new ResizeEvent(10, 5));
        session.loop.post(posted);
        assertEquals(posted, program.next());
        await(() -> this.terminal.writeCount() == 3, "second frame written");
        assertEquals(List.of("80x24", "80x24"), program.renderSizes);
        assertFalse(output().substring(mark).contains(ERASE_DISPLAY));
        session.loop.post(new QuitMsg());
        session.endNormally();
    }

    @Test
    void unchangedFrameWritesNoBytes() throws InterruptedException {
        Recorder program = new Recorder();
        program.onRender = screen -> screen.putString(2, 1, "static", Style.DEFAULT);
        Session session = start(program);
        program.next();
        await(() -> program.renders.get() == 1 && this.terminal.writeCount() == 2, "first frame written");
        session.loop.post(new Ping(1));
        program.next();
        await(() -> program.renders.get() == 2, "second render");
        session.loop.post(new QuitMsg());
        session.endNormally();
        assertEquals(3, this.terminal.writeCount());
        assertTrue(output().endsWith("static" + LEAVE));
    }

    @Test
    void drainIsBoundedPerFrame() throws InterruptedException {
        EventLoop loop = builder().build();
        for (int i = 0; i < 300; i++) {
            assertTrue(loop.post(new Ping(i)));
        }
        Recorder program = new Recorder();
        Session session = start(loop, program);
        await(() -> program.renders.get() == 3, "three renders");
        assertEquals(301, program.messages.size());
        loop.post(new QuitMsg());
        session.endNormally();
        assertEquals(3, program.renders.get());
        List<Msg> expected = new ArrayList<>();
        expected.add(INITIAL);
        for (int i = 0; i < 300; i++) {
            expected.add(new Ping(i));
        }
        expected.add(new QuitMsg());
        assertEquals(expected, program.messages);
    }

    @Test
    void drainRendersAfter256Signals() throws InterruptedException {
        EventLoop loop = builder().build();
        for (int i = 0; i < 300; i++) {
            loop.post(new Ping(i));
        }
        Recorder program = new Recorder();
        List<Integer> messagesAtRender = new CopyOnWriteArrayList<>();
        program.onRender = screen -> messagesAtRender.add(program.messages.size());
        Session session = start(loop, program);
        await(() -> messagesAtRender.size() == 3, "three renders");
        assertEquals(List.of(1, 257, 301), messagesAtRender);
        loop.post(new QuitMsg());
        session.endNormally();
    }

    @Test
    void renderGetsClearedBufferOfTerminalSize() throws InterruptedException {
        List<String> problems = new CopyOnWriteArrayList<>();
        Recorder program = new Recorder();
        program.onRender = screen -> {
            if (screen.width() != 80 || screen.height() != 24) {
                problems.add("size " + screen.width() + "x" + screen.height());
            }
            if (!screen.get(0, 0).equals(Cell.BLANK) || !screen.get(79, 23).equals(Cell.BLANK)) {
                problems.add("not blank");
            }
            if (screen.cursor().isPresent()) {
                problems.add("cursor shown");
            }
            screen.putString(0, 0, "dirty", Style.DEFAULT);
            screen.set(79, 23, new Cell("x", Style.DEFAULT));
            screen.setCursor(new Position(3, 3));
        };
        Session session = start(program);
        program.next();
        session.loop.post(new Ping(1));
        program.next();
        await(() -> program.renders.get() == 2, "second render");
        session.loop.post(new QuitMsg());
        session.endNormally();
        assertEquals(List.of(), problems);
    }

    @Test
    void zeroSizeTerminalRenders() throws InterruptedException {
        FakeTerminal empty = new FakeTerminal(new TerminalSize(0, 0));
        Recorder program = new Recorder();
        program.onUpdate = msg -> msg instanceof Ping ? Cmd.quit() : Cmd.none();
        Session session = start(builder(empty).build(), program);
        assertEquals(new Msg.Input(new ResizeEvent(0, 0)), program.next());
        await(() -> program.renders.get() == 1 && empty.writeCount() == 2, "first frame written");
        session.loop.post(new Ping(1));
        session.endNormally();
        assertEquals(List.of("0x0"), program.renderSizes);
        assertEquals(ENTER + BLANK_FULL_FRAME + LEAVE, new String(empty.output(), StandardCharsets.ISO_8859_1));
    }

    @Test
    void hugeReportedSizeIsLimitedAtTheStart() throws InterruptedException {
        FakeTerminal huge = new FakeTerminal(new TerminalSize(65535, 65535));
        Recorder program = new Recorder();
        Session session = start(builder(huge).build(), program);
        assertEquals(new Msg.Input(new ResizeEvent(2048, 2048)), program.next());
        await(() -> program.renders.get() == 1, "first frame");
        huge.setSize(new TerminalSize(65535, 10));
        assertEquals(new Msg.Input(new ResizeEvent(10, 2048)), program.next());
        // A change that the limit hides is no change: wait for two polls of the size, then make a
        // visible change; it must be the very next message.
        await(() -> program.renders.get() == 2, "second frame");
        int polls = huge.sizeQueries();
        huge.setSize(new TerminalSize(65534, 10));
        await(() -> huge.sizeQueries() >= polls + 2, "two polls of the size");
        huge.setSize(new TerminalSize(5, 10));
        assertEquals(new Msg.Input(new ResizeEvent(10, 5)), program.next());
        await(() -> program.renders.get() == 3, "third frame");
        session.loop.post(new QuitMsg());
        session.endNormally();
        assertEquals(List.of("2048x2048", "10x2048", "10x5"), program.renderSizes);
    }

    @Test
    void changeToTheLargestSizeIsLimited() throws InterruptedException {
        Recorder program = new Recorder();
        Session session = start(program);
        program.next();
        await(() -> program.renders.get() == 1, "first frame");
        this.terminal.setSize(new TerminalSize(Integer.MAX_VALUE, Integer.MAX_VALUE));
        assertEquals(new Msg.Input(new ResizeEvent(2048, 2048)), program.next());
        await(() -> program.renders.get() == 2, "second frame");
        this.terminal.setSize(new TerminalSize(2048, 2049));
        await(() -> this.terminal.sizeQueries() > 0, "poll");
        int polls = this.terminal.sizeQueries();
        await(() -> this.terminal.sizeQueries() >= polls + 2, "two polls of the size");
        this.terminal.setSize(new TerminalSize(2047, 2048));
        assertEquals(new Msg.Input(new ResizeEvent(2048, 2047)), program.next());
        session.loop.post(new QuitMsg());
        session.endNormally();
        assertEquals(List.of("80x24", "2048x2048", "2048x2047"), program.renderSizes);
    }

    @Test
    void sizeLimitsAreDocumentedValues() {
        assertEquals(2048, EventLoop.MAX_COLUMNS);
        assertEquals(2048, EventLoop.MAX_ROWS);
    }

    // ---------------------------------------------------------------- commands

    @Test
    void runSuccessMappedOnLoopThread() throws InterruptedException {
        AtomicReference<Thread> workThread = new AtomicReference<>();
        AtomicReference<Thread> mapThread = new AtomicReference<>();
        Recorder program = new Recorder();
        program.onInit = () -> Cmd.run(() -> {
            workThread.set(Thread.currentThread());
            return "value";
        }, value -> {
            mapThread.set(Thread.currentThread());
            return new Result(value);
        }, failure -> new Result(failure));
        Session session = start(program);
        program.awaitMatching(msg -> msg instanceof Result);
        assertEquals(new Result("value"), program.messages.getLast());
        assertSame(program.updateThreads.getFirst(), mapThread.get());
        assertEquals("aether-command-worker", workThread.get().getName());
        assertTrue(workThread.get().isVirtual());
        session.loop.post(new QuitMsg());
        session.endNormally();
    }

    @Test
    void runFailureMappedWithSameException() throws InterruptedException {
        IOException failure = new IOException("disk");
        AtomicReference<Thread> mapThread = new AtomicReference<>();
        Recorder program = new Recorder();
        program.onInit = () -> Cmd.run(() -> {
            throw failure;
        }, value -> new Result("success?"), thrown -> {
            mapThread.set(Thread.currentThread());
            return new Result(thrown);
        });
        Session session = start(program);
        Result result = (Result) program.awaitMatching(msg -> msg instanceof Result);
        assertSame(failure, result.value());
        assertSame(program.updateThreads.getFirst(), mapThread.get());
        session.loop.post(new QuitMsg());
        session.endNormally();
    }

    @Test
    void runNullValuePassedToOnSuccess() throws InterruptedException {
        AtomicBoolean called = new AtomicBoolean();
        Recorder program = new Recorder();
        program.onInit = () -> Cmd.<String>run(() -> null, value -> {
            called.set(value == null);
            return new Result("null");
        }, failure -> new Result(failure));
        Session session = start(program);
        assertEquals(new Result("null"), program.awaitMatching(msg -> msg instanceof Result));
        assertTrue(called.get());
        session.loop.post(new QuitMsg());
        session.endNormally();
    }

    @Test
    void runErrorEndsLoop() throws InterruptedException {
        AssertionError failure = new AssertionError("broken invariant");
        Recorder program = new Recorder();
        program.onInit = () -> Cmd.run(() -> {
            throw failure;
        }, Result::new, Result::new);
        Session session = start(program);
        assertSame(failure, session.end());
        assertTrue(output().endsWith(LEAVE));
        assertEquals(1, this.terminal.rawCloseCount());
    }

    @Test
    void workerErrorAfterStopReachesUncaughtExceptionHandler() throws InterruptedException {
        CountDownLatch workerStarted = new CountDownLatch(1);
        AssertionError failure = new AssertionError("late worker failure");
        Recorder program = new Recorder();
        program.onInit = () -> Cmd.run(() -> {
            workerStarted.countDown();
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException ignored) {
                // The session is stopping; the worker still fails fatally once it wakes up.
            }
            throw failure;
        }, Result::new, Result::new);
        Session session = start(program);
        assertTrue(workerStarted.await(WAIT.toMillis(), TimeUnit.MILLISECONDS));

        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        AtomicReference<Throwable> uncaught = new AtomicReference<>();
        CountDownLatch reported = new CountDownLatch(1);
        Thread.setDefaultUncaughtExceptionHandler((thread, throwable) -> {
            uncaught.set(throwable);
            reported.countDown();
        });
        try {
            session.loop.close();
            session.endNormally();
            assertTrue(reported.await(WAIT.toMillis(), TimeUnit.MILLISECONDS),
                    "the Error never reached an uncaught-exception handler");
            assertSame(failure, uncaught.get());
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(previous);
        }
    }

    @Test
    void workerSeesAetherContext() throws InterruptedException {
        AtomicReference<Optional<AetherContext>> seen = new AtomicReference<>();
        Recorder program = new Recorder();
        program.onInit = () -> Cmd.run(() -> {
            seen.set(AetherContext.find());
            return "done";
        }, Result::new, Result::new);
        Session session = start(builder().theme(Theme.light()).build(), program);
        program.awaitMatching(msg -> msg instanceof Result);
        assertEquals(Optional.of(new AetherContext(FakeTerminal.CAPABILITIES, Theme.light())), seen.get());
        session.loop.post(new QuitMsg());
        session.endNormally();
    }

    @Test
    void workerInterruptedOnStop() throws InterruptedException {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch interrupted = new CountDownLatch(1);
        AtomicInteger failureMappings = new AtomicInteger();
        Recorder program = new Recorder();
        program.onInit = () -> Cmd.run(() -> {
            started.countDown();
            try {
                new CountDownLatch(1).await();
                return "never";
            } catch (InterruptedException e) {
                interrupted.countDown();
                throw e;
            }
        }, Result::new, failure -> {
            failureMappings.incrementAndGet();
            return new Result(failure);
        });
        Session session = start(program);
        assertTrue(started.await(WAIT.toMillis(), TimeUnit.MILLISECONDS));
        session.loop.post(new QuitMsg());
        session.endNormally();
        assertTrue(interrupted.await(WAIT.toMillis(), TimeUnit.MILLISECONDS));
        assertEquals(0, failureMappings.get());
        assertFalse(program.messages.stream().anyMatch(msg -> msg instanceof Result));
    }

    @Test
    void mappingReturningNullFails() throws InterruptedException {
        Recorder program = new Recorder();
        program.onInit = () -> Cmd.run(() -> "value", value -> null, Result::new);
        NullPointerException success = assertInstanceOf(NullPointerException.class, start(program).end());
        assertEquals("onSuccess returned null", success.getMessage());
        assertTrue(output().endsWith(LEAVE));

        FakeTerminal other = new FakeTerminal(new TerminalSize(24, 80));
        Recorder failing = new Recorder();
        failing.onInit = () -> Cmd.run(() -> {
            throw new IOException("x");
        }, Result::new, failure -> null);
        NullPointerException failure = assertInstanceOf(NullPointerException.class,
                start(builder(other).build(), failing).end());
        assertEquals("onFailure returned null", failure.getMessage());
    }

    @Test
    void mappingExceptionEndsLoop() throws InterruptedException {
        IllegalStateException failure = new IllegalStateException("mapping");
        Recorder program = new Recorder();
        program.onInit = () -> Cmd.run(() -> "value", value -> {
            throw failure;
        }, Result::new);
        assertSame(failure, start(program).end());
        assertTrue(output().endsWith(LEAVE));
    }

    @Test
    void tickDeliversMessage() throws InterruptedException {
        AtomicReference<Thread> messageThread = new AtomicReference<>();
        Recorder program = new Recorder();
        program.onInit = () -> Cmd.tick(Duration.ZERO, at -> {
            messageThread.set(Thread.currentThread());
            return new Ticked(at);
        });
        EventLoop loop = builder().clocks(System::nanoTime, InstantSource.fixed(FIXED)).build();
        Session session = start(loop, program);
        assertEquals(new Ticked(FIXED), program.awaitMatching(msg -> msg instanceof Ticked));
        assertSame(program.updateThreads.getFirst(), messageThread.get());
        loop.post(new QuitMsg());
        session.endNormally();
    }

    @Test
    void tickMessageReturningNullFails() throws InterruptedException {
        Recorder program = new Recorder();
        program.onInit = () -> Cmd.tick(Duration.ZERO, at -> null);
        NullPointerException e = assertInstanceOf(NullPointerException.class, start(program).end());
        assertEquals("tick message returned null", e.getMessage());
        assertTrue(output().endsWith(LEAVE));
    }

    @Test
    void everyDeliversMessage() throws InterruptedException {
        AtomicInteger ticks = new AtomicInteger();
        Recorder program = new Recorder();
        program.onInit = () -> Cmd.every(Duration.ofMillis(5), Ticked::new);
        program.onUpdate = msg -> {
            if (msg instanceof Ticked) {
                return ticks.incrementAndGet() < 3 ? Cmd.every(Duration.ofMillis(5), Ticked::new) : Cmd.quit();
            }
            return Cmd.none();
        };
        start(program).endNormally();
        assertEquals(3, ticks.get());
        List<Instant> instants = program.messages.stream()
                .filter(msg -> msg instanceof Ticked)
                .map(msg -> ((Ticked) msg).at())
                .toList();
        assertEquals(3, instants.size());
    }

    @Test
    void quitSkipsRestOfBatch() throws InterruptedException {
        AtomicBoolean workStarted = new AtomicBoolean();
        EventLoop loop = builder().build();
        loop.post(new Ping(1));
        Recorder program = new Recorder();
        program.onUpdate = msg -> msg.equals(INITIAL)
                ? Cmd.batch(Cmd.quit(), Cmd.run(() -> workStarted.getAndSet(true), Result::new, Result::new),
                Cmd.mouseMode(MouseMode.ALL_MOTION))
                : Cmd.none();
        start(loop, program).endNormally();
        assertFalse(workStarted.get());
        assertEquals(List.of(INITIAL), program.messages);
        assertEquals(0, program.renders.get());
        assertEquals(ENTER + LEAVE, output());
    }

    @Test
    void mouseModeWritesSequenceOnce() throws InterruptedException {
        Recorder program = new Recorder();
        program.onUpdate = msg -> switch (msg) {
            case Ping(int number) when number == 1 -> Cmd.mouseMode(MouseMode.ALL_MOTION);
            case Ping(int number) when number == 2 -> Cmd.batch(
                    Cmd.mouseMode(MouseMode.ALL_MOTION), Cmd.mouseMode(MouseMode.OFF), Cmd.quit());
            default -> Cmd.none();
        };
        EventLoop loop = builder().build();
        Session session = start(loop, program);
        program.next();
        await(() -> this.terminal.writeCount() == 2, "first frame written");
        loop.post(new Ping(1));
        program.next();
        await(() -> this.terminal.writeCount() == 3, "mouse mode written");
        loop.post(new Ping(2));
        session.endNormally();
        assertEquals(ENTER + BLANK_FULL_FRAME
                + "\u001B[?1003l\u001B[?1002l\u001B[?1000l\u001B[?1003h\u001B[?1006h"
                + "\u001B[?1003l\u001B[?1002l\u001B[?1000l\u001B[?1006l"
                + LEAVE, output());
    }

    @Test
    void sameMouseModeWritesNothing() throws InterruptedException {
        Recorder program = new Recorder();
        program.onUpdate = msg -> Cmd.batch(Cmd.mouseMode(MouseMode.OFF), Cmd.quit());
        start(program).endNormally();
        assertEquals(ENTER + LEAVE, output());
        assertEquals(2, this.terminal.writeCount());
    }

    @Test
    void contextBoundInUpdateAndRender() throws InterruptedException {
        AetherContext expected = new AetherContext(FakeTerminal.CAPABILITIES, Theme.light());
        List<Optional<AetherContext>> seen = new CopyOnWriteArrayList<>();
        Recorder program = new Recorder();
        program.onInit = () -> {
            seen.add(AetherContext.find());
            return Cmd.batch(Cmd.tick(Duration.ZERO, at -> {
                seen.add(AetherContext.find());
                return new Ticked(at);
            }), Cmd.run(() -> "x", value -> {
                seen.add(AetherContext.find());
                return new Result(value);
            }, Result::new));
        };
        program.onUpdate = msg -> {
            seen.add(AetherContext.find());
            return msg instanceof QuitMsg ? Cmd.quit() : Cmd.none();
        };
        program.onRender = screen -> seen.add(AetherContext.find());
        EventLoop loop = builder().theme(Theme.light()).build();
        Session session = start(loop, program);
        program.awaitMatching(msg -> msg instanceof Ticked);
        if (program.messages.stream().noneMatch(msg -> msg instanceof Result)) {
            program.awaitMatching(msg -> msg instanceof Result);
        }
        await(() -> program.renders.get() >= 2, "renders");
        loop.post(new QuitMsg());
        session.endNormally();
        assertTrue(seen.size() >= 8, "calls seen: " + seen.size());
        for (Optional<AetherContext> context : seen) {
            assertEquals(Optional.of(expected), context);
        }
    }

    // ---------------------------------------------------------------- terminal closed during a session

    @Test
    void terminalClosedDuringSessionResetsTheModesFirstAndEndsNormally() throws InterruptedException {
        Recorder program = new Recorder();
        program.onUpdate = msg -> msg instanceof Ping ? Cmd.mouseMode(MouseMode.ALL_MOTION) : Cmd.none();
        Session session = start(program);
        program.next();
        session.loop.post(new Ping(1));
        program.next();
        await(() -> output().contains("\u001B[?1003h"), "mouse mode written");
        this.terminal.close();
        session.endNormally();
        assertTrue(output().endsWith(LEAVE), output());
        assertEquals(1, occurrences(output(), LEAVE));
    }

    // ---------------------------------------------------------------- shutdown hook

    @Test
    void restoreForShutdownWritesLeaveSessionOnce() throws InterruptedException, IOException {
        EventLoop loop = builder().build();
        Recorder program = new Recorder();
        Session session = start(loop, program);
        program.next();
        await(() -> this.terminal.writeCount() == 2, "first frame written");
        loop.restoreForShutdown();
        loop.restoreForShutdown();
        loop.post(new QuitMsg());
        session.endNormally();
        assertEquals(1, occurrences(output(), LEAVE));
        assertEquals(ENTER + BLANK_FULL_FRAME + LEAVE, output());
    }

    @Test
    void restoreForShutdownBeforeSessionWritesNothing() throws IOException {
        EventLoop loop = builder().build();
        loop.restoreForShutdown();
        assertEquals(0, this.terminal.writeCount());
    }

    @Test
    void restoreForShutdownStopsLoopAndSuppressesLaterWrites() throws InterruptedException, IOException {
        Recorder program = new Recorder();
        program.onUpdate = msg -> msg instanceof Ping ? Cmd.mouseMode(MouseMode.ALL_MOTION) : Cmd.none();
        EventLoop loop = builder().build();
        Session session = start(loop, program);
        program.next();
        await(() -> this.terminal.writeCount() == 2, "first frame written");
        loop.restoreForShutdown();
        assertFalse(loop.post(new Ping(1)), "a message posted after the hook restore must be dropped");
        session.endNormally();
        assertEquals(1, occurrences(output(), LEAVE));
        assertTrue(output().endsWith(LEAVE), output());
        assertFalse(output().contains("\u001B[?1003h"), "no mouse mode change after the hook restore: " + output());
    }

    @Test
    void restoreForShutdownGivesUpAfterItsWaitButTeardownStillRestores() throws InterruptedException, IOException {
        EventLoop loop = builder().build();
        Recorder program = new Recorder();
        program.onUpdate = msg -> msg instanceof Ping ? Cmd.mouseMode(MouseMode.BUTTONS)
                : msg instanceof QuitMsg ? Cmd.quit() : Cmd.none();
        Session session = start(loop, program);
        program.next();
        await(() -> this.terminal.writeCount() == 2, "first frame written");
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch writing = this.terminal.blockNextWrite(release);
        loop.post(new Ping(1));
        assertTrue(writing.await(WAIT.toMillis(), TimeUnit.MILLISECONDS));
        // The write stays blocked until the latch is released below, so a hook that waited for it
        // without a bound would never return.
        assertTimeoutPreemptively(WAIT, () -> loop.restoreForShutdown(Duration.ofMillis(50)),
                "the hook waited beyond its bound for the write in flight");
        release.countDown();
        // The hook gave up on the in-flight write, but the one-time restore stays with the loop:
        // its own teardown still writes leaveSession() once it stops, so the session is never
        // left with the alternate screen or mouse tracking on.
        loop.post(new QuitMsg());
        session.endNormally();
        assertEquals(1, occurrences(output(), LEAVE));
        assertTrue(output().endsWith(LEAVE), output());
        assertTrue(output().contains("\u001B[?1000h\u001B[?1006h"), output());
    }

    @Test
    void restoreForShutdownWaitsUntilTheBlockedWriteAndTheTeardownHaveRestored()
            throws InterruptedException {
        EventLoop loop = builder().build();
        Recorder program = new Recorder();
        program.onUpdate = msg -> msg instanceof Ping ? Cmd.mouseMode(MouseMode.ALL_MOTION) : Cmd.none();
        Session session = start(loop, program);
        program.next();
        await(() -> this.terminal.writeCount() == 2, "first frame written");
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch writing = this.terminal.blockNextWrite(release);
        loop.post(new Ping(1));
        assertTrue(writing.await(WAIT.toMillis(), TimeUnit.MILLISECONDS));
        AtomicReference<String> atReturn = new AtomicReference<>();
        AtomicReference<Throwable> hookFailure = new AtomicReference<>();
        Thread hook = Thread.ofPlatform().name("test-shutdown-hook").start(() -> {
            try {
                loop.restoreForShutdown(WAIT);
            } catch (Throwable t) {
                hookFailure.set(t);
            }
            atReturn.set(output());
        });
        // The JVM ends as soon as the hook returns, so the hook must not return before the reset
        // is written. Release the write only once the hook waits for the teardown (or has
        // wrongly returned already).
        await(() -> !hook.isAlive() || waitsOnLatch(hook), "the hook to wait for the teardown");
        release.countDown();
        assertTrue(hook.join(WAIT), "the hook did not return");
        assertNull(hookFailure.get());
        session.endNormally();
        assertTrue(atReturn.get().endsWith(LEAVE), "reset not written when the hook returned: " + atReturn.get());
        assertEquals(1, occurrences(output(), LEAVE));
    }

    /** Whether the thread is parked in a {@link CountDownLatch}, which is how the hook waits for the teardown. */
    private static boolean waitsOnLatch(@NotNull final Thread thread) {
        for (StackTraceElement frame : thread.getStackTrace()) {
            if (frame.getClassName().equals(CountDownLatch.class.getName())) {
                return true;
            }
        }
        return false;
    }
}

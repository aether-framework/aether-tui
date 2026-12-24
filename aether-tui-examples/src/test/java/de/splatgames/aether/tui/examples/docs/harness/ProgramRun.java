package de.splatgames.aether.tui.examples.docs.harness;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.render.ScreenBuffer;

import java.time.Duration;
import java.util.function.Predicate;

/** Runs a program on the real event loop with a {@link MemoryTerminal}. */
// @start region="harness-program-run"
public final class ProgramRun implements AutoCloseable {

    /** Long, because it only ends a test that hangs. */
    private static final Duration LIMIT = Duration.ofMinutes(1);

    private final MemoryTerminal terminal;
    private final EventLoop loop;
    private final Thread thread;
    private String screen = "";
    private boolean ended;
    private Throwable failure;

    private ProgramRun(Program program, int columns, int rows) {
        terminal = new MemoryTerminal(columns, rows);
        loop = EventLoop.builder(terminal)
                .pollInterval(Duration.ofMillis(10))
                .build();
        thread = Thread.ofVirtual().unstarted(() -> run(new Watched(program)));
    }

    public static ProgramRun start(Program program, int columns, int rows) {
        ProgramRun run = new ProgramRun(program, columns, rows);
        run.thread.start();
        return run;
    }

    public MemoryTerminal terminal() {
        return terminal;
    }

    public EventLoop loop() {
        return loop;
    }

    public void type(String keys) {
        terminal.type(keys);
    }

    /** The last rendered screen, without spaces at the end of a row. */
    public synchronized String screen() {
        return screen;
    }

    /** Waits until the screen holds the text, and returns the screen. */
    public String await(String text) {
        return await(shown -> shown.contains(text), "'" + text + "'");
    }

    public String await(Predicate<String> condition, String expected) {
        return await(() -> condition.test(screen), expected);
    }

    /** Waits until the program has quit and the terminal is given back. */
    public void awaitEnd() {
        await(() -> ended, "the end of the program");
    }

    @Override
    public void close() {
        loop.close();
        terminal.close();
    }

    private interface Condition {
        boolean isMet();
    }

    private synchronized String await(Condition condition, String expected) {
        long end = System.nanoTime() + LIMIT.toNanos();
        while (!condition.isMet()) {
            long left = Duration.ofNanos(end - System.nanoTime()).toMillis();
            if (ended || left <= 0) {
                throw new AssertionError(
                        "expected " + expected + ", but the screen is:\n" + screen, failure);
            }
            try {
                wait(left);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new AssertionError("interrupted", e);
            }
        }
        if (ended && failure != null) {
            throw new AssertionError("the program failed", failure);
        }
        return screen;
    }

    private void run(Program program) {
        Throwable thrown = null;
        try {
            loop.run(program);
        } catch (Throwable t) {
            thrown = t;
        }
        synchronized (this) {
            failure = thrown;
            ended = true;
            notifyAll();
        }
    }

    private synchronized void show(String text) {
        screen = text;
        notifyAll();
    }

    /** Passes every call on and keeps the screen of each render. */
    private final class Watched implements Program {

        private final Program program;

        private Watched(Program program) {
            this.program = program;
        }

        @Override
        public Cmd init() {
            return program.init();
        }

        @Override
        public Cmd update(Msg msg) {
            return program.update(msg);
        }

        @Override
        public void render(ScreenBuffer buffer) {
            program.render(buffer);
            show(Screens.text(buffer.toFrame()));
        }
    }
}
// @end

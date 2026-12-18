package de.splatgames.aether.tui.core;

import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CmdTest {

    private record Note(@NotNull String text) implements Msg {
    }

    @NotNull
    private static final Callable<String> WORK = () -> "value";
    @SuppressWarnings("UnnecessaryLambda")
    @NotNull
    private static final Function<Object, Msg> ON_SUCCESS = value -> new Note("ok");
    @SuppressWarnings("UnnecessaryLambda")
    @NotNull
    private static final Function<Exception, Msg> ON_FAILURE = failure -> new Note("failed");
    @SuppressWarnings("UnnecessaryLambda")
    @NotNull
    private static final Function<Instant, Msg> MESSAGE = at -> new Note("tick");

    private static void assertNpe(@NotNull final String name, @NotNull final Runnable call) {
        NullPointerException e = assertThrows(NullPointerException.class, call::run);
        assertEquals(name, e.getMessage());
    }

    @Test
    void noneAndQuitAreShared() {
        assertSame(Cmd.none(), Cmd.none());
        assertSame(Cmd.quit(), Cmd.quit());
        assertInstanceOf(Cmd.None.class, Cmd.none());
        assertInstanceOf(Cmd.Quit.class, Cmd.quit());
        assertEquals(new Cmd.None(), Cmd.none());
        assertEquals(new Cmd.Quit(), Cmd.quit());
    }

    @Test
    void factoriesRejectNull() {
        assertNpe("work", () -> Cmd.run(null, ON_SUCCESS, ON_FAILURE));
        assertNpe("onSuccess", () -> Cmd.run(WORK, null, ON_FAILURE));
        assertNpe("onFailure", () -> Cmd.run(WORK, ON_SUCCESS, null));
        assertNpe("delay", () -> Cmd.tick(null, MESSAGE));
        assertNpe("message", () -> Cmd.tick(Duration.ZERO, null));
        assertNpe("interval", () -> Cmd.every(null, MESSAGE));
        assertNpe("message", () -> Cmd.every(Duration.ofMillis(1), null));
        assertNpe("mode", () -> Cmd.mouseMode(null));
        assertNpe("commands", () -> Cmd.batch((List<Cmd>) null));
        assertThrows(NullPointerException.class, () -> Cmd.batch(Cmd.quit(), null));
        assertThrows(NullPointerException.class, () -> Cmd.batch(Arrays.asList(Cmd.quit(), null)));
        assertNpe("commands", () -> new Cmd.Batch(null));
        assertNpe("delay", () -> new Cmd.Tick(null, false, MESSAGE));
        assertNpe("message", () -> new Cmd.Tick(Duration.ZERO, false, null));
        assertNpe("work", () -> new Cmd.Run<String>(null, ON_SUCCESS, ON_FAILURE));
        assertNpe("onSuccess", () -> new Cmd.Run<String>(WORK, null, ON_FAILURE));
        assertNpe("onFailure", () -> new Cmd.Run<String>(WORK, ON_SUCCESS, null));
        assertNpe("mode", () -> new Cmd.SetMouseMode(null));
    }

    @Test
    void batchOfNothingIsNone() {
        assertSame(Cmd.none(), Cmd.batch());
        assertSame(Cmd.none(), Cmd.batch(List.of()));
        assertSame(Cmd.none(), Cmd.batch(Cmd.none(), Cmd.none()));
    }

    @Test
    void batchOfOneIsThatCommand() {
        Cmd mouse = Cmd.mouseMode(MouseMode.DRAG);
        assertSame(mouse, Cmd.batch(mouse));
        assertSame(mouse, Cmd.batch(Cmd.none(), mouse, Cmd.none()));
        assertSame(mouse, Cmd.batch(List.of(mouse)));
    }

    @Test
    void batchDropsNoneKeepsOrder() {
        Cmd first = Cmd.mouseMode(MouseMode.BUTTONS);
        Cmd second = Cmd.tick(Duration.ofMillis(5), MESSAGE);
        Cmd third = Cmd.quit();
        Cmd batch = Cmd.batch(Cmd.none(), first, Cmd.none(), second, third, Cmd.none());
        assertEquals(new Cmd.Batch(List.of(first, second, third)), batch);
        assertEquals(new Cmd.Batch(List.of(first, third)), Cmd.batch(List.of(first, Cmd.none(), third)));
    }

    @Test
    void batchDoesNotFlattenNested() {
        Cmd inner = new Cmd.Batch(List.of(Cmd.quit(), Cmd.mouseMode(MouseMode.OFF)));
        Cmd other = Cmd.mouseMode(MouseMode.ALL_MOTION);
        Cmd outer = Cmd.batch(inner, other);
        assertEquals(new Cmd.Batch(List.of(inner, other)), outer);

        Cmd nestedNone = new Cmd.Batch(List.of(Cmd.none()));
        assertSame(nestedNone, Cmd.batch(nestedNone));
    }

    @Test
    void batchRecordCopiesList() {
        List<Cmd> source = new ArrayList<>(List.of(Cmd.quit()));
        Cmd.Batch batch = new Cmd.Batch(source);
        source.add(Cmd.none());
        assertEquals(List.of(Cmd.quit()), batch.commands());
        assertThrows(UnsupportedOperationException.class, () -> batch.commands().add(Cmd.none()));
        assertEquals(0, new Cmd.Batch(List.of()).commands().size());
    }

    @Test
    void batchRecordRejectsNullElement() {
        assertThrows(NullPointerException.class, () -> new Cmd.Batch(Arrays.asList(Cmd.quit(), null)));
    }

    @Test
    void batchVarargsNullArrayThrows() {
        assertNpe("commands", () -> Cmd.batch((Cmd[]) null));
    }

    @Test
    void tickRejectsNegativeDelay() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Cmd.tick(Duration.ofNanos(-1), MESSAGE));
        assertEquals("delay must not be negative: PT-0.000000001S", e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> new Cmd.Tick(Duration.ofMillis(-5), false, MESSAGE));
    }

    @Test
    void tickAcceptsZero() {
        Cmd.Tick tick = assertInstanceOf(Cmd.Tick.class, Cmd.tick(Duration.ZERO, MESSAGE));
        assertEquals(Duration.ZERO, tick.delay());
        assertFalse(tick.aligned());
        assertSame(MESSAGE, tick.message());
    }

    @Test
    void everyRejectsZero() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Cmd.every(Duration.ZERO, MESSAGE));
        assertEquals("interval must be positive: PT0S", e.getMessage());
        IllegalArgumentException record = assertThrows(IllegalArgumentException.class,
                () -> new Cmd.Tick(Duration.ZERO, true, MESSAGE));
        assertEquals("interval must be positive: PT0S", record.getMessage());
    }

    @Test
    void everyRejectsNegative() {
        assertThrows(IllegalArgumentException.class, () -> Cmd.every(Duration.ofMillis(-100), MESSAGE));
        assertThrows(IllegalArgumentException.class, () -> new Cmd.Tick(Duration.ofMillis(-100), true, MESSAGE));
    }

    @Test
    void everyIsAlignedTick() {
        Cmd.Tick tick = assertInstanceOf(Cmd.Tick.class, Cmd.every(Duration.ofMillis(100), MESSAGE));
        assertEquals(Duration.ofMillis(100), tick.delay());
        assertTrue(tick.aligned());
        assertSame(MESSAGE, tick.message());
    }

    @Test
    void tickAcceptsHugeDuration() {
        Cmd.Tick tick = assertInstanceOf(Cmd.Tick.class, Cmd.tick(Duration.ofDays(1_000_000), MESSAGE));
        assertEquals(Duration.ofDays(1_000_000), tick.delay());
        Cmd.Tick every = assertInstanceOf(Cmd.Tick.class, Cmd.every(Duration.ofSeconds(Long.MAX_VALUE), MESSAGE));
        assertEquals(Duration.ofSeconds(Long.MAX_VALUE), every.delay());
    }

    @Test
    void runRecordExposesFunctions() {
        Cmd.Run<?> run = assertInstanceOf(Cmd.Run.class, Cmd.run(WORK, ON_SUCCESS, ON_FAILURE));
        assertSame(WORK, run.work());
        assertSame(ON_SUCCESS, run.onSuccess());
        assertSame(ON_FAILURE, run.onFailure());
    }

    @Test
    void mouseModeRejectsNull() {
        assertNpe("mode", () -> Cmd.mouseMode(null));
        assertEquals(new Cmd.SetMouseMode(MouseMode.BUTTONS), Cmd.mouseMode(MouseMode.BUTTONS));
    }
}

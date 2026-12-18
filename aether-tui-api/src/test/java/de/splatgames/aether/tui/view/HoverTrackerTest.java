package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HoverTrackerTest {

    @NotNull
    private final List<String> log = new ArrayList<>();
    @NotNull
    private final HoverTracker tracker = new HoverTracker();

    private record Marker(@NotNull String name) implements Msg {
    }

    /**
     * A hoverable over a fixed region that logs "name.callback" (including every hit test) and
     * whose enter, exit and click commands can be replaced.
     */
    private final class Target implements Hoverable {
        @NotNull
        private final String name;
        @NotNull
        Region bounds;
        @NotNull
        Supplier<Cmd> enter = Cmd::none;
        @NotNull
        Supplier<Cmd> exit = Cmd::none;
        @NotNull
        Supplier<Cmd> click = Cmd::none;
        boolean failContains;

        Target(@NotNull final String name, @NotNull final Region bounds) {
            this.name = name;
            this.bounds = bounds;
        }

        @Override
        public boolean contains(final int x, final int y) {
            log.add(this.name + ".contains");
            if (this.failContains) {
                throw new IllegalStateException("contains failed");
            }
            return this.bounds.contains(x, y);
        }

        @Override
        @NotNull
        public Cmd onHoverEnter() {
            log.add(this.name + ".enter");
            return this.enter.get();
        }

        @Override
        @NotNull
        public Cmd onHoverExit() {
            log.add(this.name + ".exit hovered=" + tracker.hovered().map(t -> ((Target) t).name).orElse("none"));
            return this.exit.get();
        }

        @Override
        @NotNull
        public Cmd onClick(@NotNull final MouseEvent event) {
            log.add(this.name + ".click " + event.button());
            return this.click.get();
        }
    }

    @NotNull
    private static MouseEvent move(final int x, final int y) {
        return new MouseEvent(MouseEvent.Action.MOVE, MouseEvent.Button.NONE, x, y, Modifiers.NONE);
    }

    @NotNull
    private static MouseEvent press(final int x, final int y, @NotNull final MouseEvent.Button button) {
        return new MouseEvent(MouseEvent.Action.PRESS, button, x, y, Modifiers.NONE);
    }

    @NotNull
    private static Cmd marker(@NotNull final String name) {
        return Cmd.tick(Duration.ZERO, at -> new Marker(name));
    }

    @NotNull
    private Target target(@NotNull final String name, final int x, final int y, final int width, final int height) {
        Target target = new Target(name, new Region(x, y, width, height));
        this.tracker.register(target);
        return target;
    }

    @Test
    void moveIntoTargetEnters() {
        Target a = target("a", 0, 0, 5, 1);
        Cmd entered = marker("enter a");
        a.enter = () -> entered;
        DispatchResult result = this.tracker.handle(move(2, 0));
        assertEquals(new DispatchResult.Consumed(entered), result);
        assertEquals(Optional.of(a), this.tracker.hovered());
        assertEquals(List.of("a.contains", "a.enter"), this.log);
    }

    @Test
    void moveBetweenTargetsExitsThenEnters() {
        Target a = target("a", 0, 0, 5, 1);
        Target b = target("b", 0, 1, 5, 1);
        DispatchResult ignored = this.tracker.handle(move(0, 0));
        this.log.clear();
        Cmd exitA = marker("exit a");
        Cmd enterB = marker("enter b");
        a.exit = () -> exitA;
        b.enter = () -> enterB;
        DispatchResult result = this.tracker.handle(move(4, 1));
        assertEquals(new DispatchResult.Consumed(new Cmd.Batch(List.of(exitA, enterB))), result);
        assertEquals(List.of("b.contains", "a.exit hovered=a", "b.enter"), this.log);
        assertSame(b, this.tracker.hovered().orElseThrow());
    }

    @Test
    void moveToEmptySpaceExits() {
        Target a = target("a", 0, 0, 5, 1);
        DispatchResult ignored = this.tracker.handle(move(1, 0));
        this.log.clear();
        Cmd exit = marker("exit");
        a.exit = () -> exit;
        assertEquals(new DispatchResult.Consumed(exit), this.tracker.handle(move(1, 3)));
        assertEquals(List.of("a.contains", "a.exit hovered=a"), this.log);
        assertEquals(Optional.empty(), this.tracker.hovered());
    }

    @Test
    void moveInEmptySpaceIsIgnored() {
        target("a", 0, 0, 5, 1);
        assertSame(DispatchResult.ignored(), this.tracker.handle(move(9, 9)));
        assertSame(DispatchResult.ignored(), this.tracker.handle(move(8, 9)));
        assertEquals(List.of("a.contains", "a.contains"), this.log);
        assertSame(DispatchResult.ignored(), new HoverTracker().handle(move(0, 0)));
        assertSame(DispatchResult.ignored(), new HoverTracker().handle(press(0, 0, MouseEvent.Button.LEFT)));
    }

    @Test
    void moveWithinTargetIsConsumedWithoutCallbacks() {
        Target a = target("a", 0, 0, 5, 1);
        DispatchResult ignored = this.tracker.handle(move(0, 0));
        this.log.clear();
        a.enter = () -> marker("unexpected");
        assertEquals(new DispatchResult.Consumed(Cmd.none()), this.tracker.handle(move(4, 0)));
        assertEquals(List.of("a.contains"), this.log);
    }

    @Test
    void laterRegisteredTargetWins() {
        Target below = target("below", 0, 0, 10, 10);
        Target above = target("above", 2, 2, 3, 3);
        DispatchResult ignored = this.tracker.handle(move(3, 3));
        assertEquals(List.of("above.contains", "above.enter"), this.log);
        assertSame(above, this.tracker.hovered().orElseThrow());
        this.log.clear();
        ignored = this.tracker.handle(move(0, 0));
        assertEquals(List.of("above.contains", "below.contains", "above.exit hovered=above", "below.enter"), this.log);
        assertSame(below, this.tracker.hovered().orElseThrow());
    }

    @Test
    void pressEntersThenClicks() {
        Target a = target("a", 0, 0, 5, 1);
        Cmd enter = marker("enter");
        Cmd click = marker("click");
        a.enter = () -> enter;
        a.click = () -> click;
        DispatchResult result = this.tracker.handle(press(1, 0, MouseEvent.Button.RIGHT));
        assertEquals(List.of("a.contains", "a.enter", "a.click RIGHT"), this.log);
        assertEquals(new DispatchResult.Consumed(new Cmd.Batch(List.of(enter, click))), result);
        this.log.clear();
        assertEquals(new DispatchResult.Consumed(click), this.tracker.handle(press(2, 0, MouseEvent.Button.LEFT)));
        assertEquals(List.of("a.contains", "a.click LEFT"), this.log);
    }

    @Test
    void releaseDoesNotClick() {
        Target a = target("a", 0, 0, 5, 1);
        a.click = () -> marker("unexpected");
        MouseEvent release = new MouseEvent(MouseEvent.Action.RELEASE, MouseEvent.Button.NONE, 1, 0, Modifiers.NONE);
        assertEquals(new DispatchResult.Consumed(Cmd.none()), this.tracker.handle(release));
        assertEquals(List.of("a.contains", "a.enter"), this.log);
        this.log.clear();
        assertEquals(new DispatchResult.Consumed(Cmd.none()), this.tracker.handle(release));
        assertEquals(List.of("a.contains"), this.log);
    }

    @Test
    void scrollAndDragUpdateHover() {
        Target a = target("a", 0, 0, 5, 1);
        Target b = target("b", 0, 1, 5, 1);
        DispatchResult ignored = this.tracker.handle(
                new MouseEvent(MouseEvent.Action.SCROLL_DOWN, MouseEvent.Button.NONE, 0, 0, Modifiers.NONE));
        assertSame(a, this.tracker.hovered().orElseThrow());
        ignored = this.tracker.handle(new MouseEvent(MouseEvent.Action.DRAG, MouseEvent.Button.LEFT, 0, 1,
                Modifiers.NONE));
        assertSame(b, this.tracker.hovered().orElseThrow());
        assertEquals(List.of("b.contains", "a.contains", "a.enter", "b.contains", "a.exit hovered=a", "b.enter"),
                this.log);
    }

    @Test
    void coordinatesBeyondScreenMiss() {
        target("a", 70, 20, 10, 4);
        DispatchResult ignored = this.tracker.handle(move(75, 21));
        this.log.clear();
        MouseEvent outside = new MouseEvent(MouseEvent.Action.DRAG, MouseEvent.Button.LEFT, 5000, Integer.MAX_VALUE,
                Modifiers.NONE);
        assertEquals(new DispatchResult.Consumed(Cmd.none()), this.tracker.handle(outside));
        assertEquals(List.of("a.contains", "a.exit hovered=a"), this.log);
        assertSame(DispatchResult.ignored(), this.tracker.handle(outside));
    }

    @Test
    void unregisterHoveredExits() {
        Target a = target("a", 0, 0, 5, 1);
        DispatchResult ignored = this.tracker.handle(move(0, 0));
        this.log.clear();
        Cmd exit = marker("exit");
        a.exit = () -> {
            assertEquals(List.of(a), this.tracker.targets());
            return exit;
        };
        assertSame(exit, this.tracker.unregister(a));
        assertEquals(List.of("a.exit hovered=a"), this.log);
        assertEquals(Optional.empty(), this.tracker.hovered());
        assertTrue(this.tracker.isEmpty());
    }

    @Test
    void unregisterNotHoveredRunsNoCallback() {
        Target a = target("a", 0, 0, 5, 1);
        Target b = target("b", 0, 1, 5, 1);
        DispatchResult ignored = this.tracker.handle(move(0, 0));
        this.log.clear();
        assertSame(Cmd.none(), this.tracker.unregister(b));
        assertEquals(List.of(), this.log);
        assertEquals(List.of(a), this.tracker.targets());
        assertSame(a, this.tracker.hovered().orElseThrow());
    }

    @Test
    void unregisterAbsentReturnsNone() {
        Target a = target("a", 0, 0, 5, 1);
        assertSame(Cmd.none(), this.tracker.unregister(new Target("stranger", new Region(0, 0, 1, 1))));
        assertEquals(List.of(a), this.tracker.targets());
    }

    @Test
    void clearExitsButKeepsTargets() {
        Target a = target("a", 0, 0, 5, 1);
        assertSame(Cmd.none(), this.tracker.clear());
        DispatchResult ignored = this.tracker.handle(move(0, 0));
        this.log.clear();
        Cmd exit = marker("exit");
        a.exit = () -> exit;
        assertSame(exit, this.tracker.clear());
        assertEquals(List.of("a.exit hovered=a"), this.log);
        assertEquals(Optional.empty(), this.tracker.hovered());
        assertEquals(List.of(a), this.tracker.targets());
        assertSame(Cmd.none(), this.tracker.clear());
        this.log.clear();
        ignored = this.tracker.handle(move(1, 0));
        assertEquals(List.of("a.contains", "a.enter"), this.log);
    }

    @Test
    void registerDuplicateThrows() {
        Target a = target("a", 0, 0, 5, 1);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> this.tracker.register(a));
        assertEquals("already registered", e.getMessage());
        assertEquals(List.of(a), this.tracker.targets());
    }

    @Test
    void mutationFromCallbackThrows() {
        Target a = target("a", 0, 0, 5, 1);
        Target b = target("b", 0, 1, 5, 1);
        List<RuntimeException> failures = new ArrayList<>();
        a.enter = () -> {
            try {
                this.tracker.register(new Target("c", new Region(0, 0, 1, 1)));
            } catch (IllegalStateException e) {
                failures.add(e);
            }
            try {
                Cmd ignored = this.tracker.unregister(b);
            } catch (IllegalStateException e) {
                failures.add(e);
            }
            try {
                Cmd ignored = this.tracker.clear();
            } catch (IllegalStateException e) {
                failures.add(e);
            }
            try {
                DispatchResult ignored = this.tracker.handle(move(0, 1));
            } catch (IllegalStateException e) {
                failures.add(e);
            }
            return Cmd.none();
        };
        DispatchResult ignored = this.tracker.handle(move(0, 0));
        assertEquals(4, failures.size());
        for (RuntimeException failure : failures) {
            assertEquals("the hover tracker must not change while notifying a target", failure.getMessage());
        }
        assertEquals(List.of(a, b), this.tracker.targets());
        assertSame(a, this.tracker.hovered().orElseThrow());

        a.exit = () -> {
            throw new IllegalArgumentException("exit failed");
        };
        assertThrows(IllegalArgumentException.class, this.tracker::clear);
        assertSame(a, this.tracker.hovered().orElseThrow());
        a.exit = Cmd::none;
        assertSame(Cmd.none(), this.tracker.clear());
    }

    @Test
    void throwingContainsLeavesStateUnchanged() {
        Target a = target("a", 0, 0, 5, 1);
        Target b = target("b", 0, 1, 5, 1);
        DispatchResult ignored = this.tracker.handle(move(0, 0));
        this.log.clear();
        b.failContains = true;
        IllegalStateException e = assertThrows(IllegalStateException.class, () -> this.tracker.handle(move(0, 1)));
        assertEquals("contains failed", e.getMessage());
        assertEquals(List.of("b.contains"), this.log);
        assertSame(a, this.tracker.hovered().orElseThrow());
        b.failContains = false;
        this.log.clear();
        ignored = this.tracker.handle(move(0, 1));
        assertEquals(List.of("b.contains", "a.exit hovered=a", "b.enter"), this.log);
    }

    @Test
    void defaultHoverableCallbacksReturnNone() {
        Hoverable plain = (x, y) -> true;
        assertSame(Cmd.none(), plain.onHoverEnter());
        assertSame(Cmd.none(), plain.onHoverExit());
        assertSame(Cmd.none(), plain.onClick(press(0, 0, MouseEvent.Button.LEFT)));
        this.tracker.register(plain);
        assertEquals(new DispatchResult.Consumed(Cmd.none()), this.tracker.handle(press(0, 0, MouseEvent.Button.LEFT)));
    }

    @Test
    void targetsSnapshotIsUnmodifiable() {
        Target a = target("a", 0, 0, 1, 1);
        List<Hoverable> targets = this.tracker.targets();
        assertThrows(UnsupportedOperationException.class, targets::clear);
        target("b", 1, 0, 1, 1);
        assertEquals(List.of(a), targets);
    }

    @Test
    void nullResultsThrow() {
        Target a = target("a", 0, 0, 5, 1);
        a.enter = () -> null;
        assertEquals("onHoverEnter returned null",
                assertThrows(NullPointerException.class, () -> this.tracker.handle(move(0, 0))).getMessage());
        a.enter = Cmd::none;
        a.click = () -> null;
        assertEquals("onClick returned null", assertThrows(NullPointerException.class,
                () -> this.tracker.handle(press(0, 0, MouseEvent.Button.LEFT))).getMessage());
        a.exit = () -> null;
        assertEquals("onHoverExit returned null",
                assertThrows(NullPointerException.class, this.tracker::clear).getMessage());
    }

    @Test
    void nullArgumentsThrow() {
        assertEquals("target", assertThrows(NullPointerException.class,
                () -> this.tracker.register(null)).getMessage());
        assertEquals("target", assertThrows(NullPointerException.class,
                () -> this.tracker.unregister(null)).getMessage());
        assertEquals("event", assertThrows(NullPointerException.class, () -> this.tracker.handle(null)).getMessage());
    }
}

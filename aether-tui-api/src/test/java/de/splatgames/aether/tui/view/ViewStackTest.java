package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.input.PasteEvent;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.render.Frame;
import de.splatgames.aether.tui.render.Position;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ViewStackTest {

    @NotNull
    private static final String RENDERING = "the view stack must not change while rendering";
    @NotNull
    private static final String DISPATCHING = "the view stack is already dispatching";
    @NotNull
    private static final Msg KEY = new Msg.Input(new KeyEvent.CharKey('x', Modifiers.NONE));
    @NotNull
    private static final Msg PASTE = new Msg.Input(new PasteEvent("pasted"));
    @NotNull
    private static final Msg MOUSE = new Msg.Input(
            new MouseEvent(MouseEvent.Action.MOVE, MouseEvent.Button.NONE, 4, 2, Modifiers.NONE));
    @NotNull
    private static final Msg RESIZE = new Msg.Input(new ResizeEvent(80, 24));

    private record AppMsg(@NotNull String text) implements Msg {
    }

    private record Marker(@NotNull String name) implements Msg {
    }

    @NotNull
    private final List<String> log = new ArrayList<>();
    @NotNull
    private final ViewStack stack = new ViewStack();

    @NotNull
    private RecordingView view(@NotNull final String name) {
        return new RecordingView(name, this.log);
    }

    @NotNull
    private static Cmd marker(@NotNull final String name) {
        return Cmd.tick(Duration.ZERO, at -> new Marker(name));
    }

    @NotNull
    private static List<Cmd> commands(@NotNull final Cmd command) {
        return switch (command) {
            case Cmd.None none -> List.of();
            case Cmd.Batch batch -> batch.commands();
            default -> List.of(command);
        };
    }

    private static void assertCommands(@NotNull final List<Cmd> expected, @NotNull final Cmd actual) {
        List<Cmd> commands = commands(actual);
        assertEquals(expected.size(), commands.size(), "commands " + commands);
        for (int i = 0; i < expected.size(); i++) {
            Cmd want = expected.get(i);
            Cmd got = commands.get(i);
            if (want instanceof Cmd.Tick) {
                assertSame(want, got, "command " + i);
            } else {
                assertEquals(want, got, "command " + i);
            }
        }
    }

    private static void assertIse(@NotNull final String message, @NotNull final Executable call) {
        IllegalStateException e = assertThrows(IllegalStateException.class, call);
        assertEquals(message, e.getMessage());
    }

    private static void assertNpe(@NotNull final String message, @NotNull final Executable call) {
        NullPointerException e = assertThrows(NullPointerException.class, call);
        assertEquals(message, e.getMessage());
    }

    @NotNull
    private Cmd start(@NotNull final RecordingView... views) {
        for (RecordingView view : views) {
            this.stack.push(view);
        }
        Cmd command = this.stack.init();
        this.log.clear();
        return command;
    }

    @Test
    void initOnEmptyStackQuits() {
        assertSame(Cmd.quit(), this.stack.init());
        assertTrue(this.stack.isEmpty());
    }

    @Test
    void initEntersPrePushedViewsInOrder() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        Cmd enterA = marker("enter A");
        Cmd suspendA = marker("suspend A");
        Cmd enterB = marker("enter B");
        a.enter = () -> enterA;
        a.suspend = () -> suspendA;
        b.enter = () -> enterB;
        this.stack.push(a);
        this.stack.push(b);
        assertEquals(List.of(), this.log);
        Cmd result = this.stack.init();
        assertEquals(List.of("A.onEnter", "A.onSuspend", "B.onEnter"), this.log);
        assertCommands(List.of(enterA, suspendA, enterB), result);
        assertTrue(a.context().isOnStack());
        assertFalse(a.context().isTop());
        assertTrue(b.context().isTop());
    }

    @Test
    void operationsBeforeInitRunNoCallbacks() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        RecordingView c = view("C");
        RecordingView d = view("D");
        this.stack.push(a);
        this.stack.push(b);
        this.stack.push(c);
        assertSame(c, this.stack.pop());
        this.stack.replace(d);
        assertTrue(this.stack.remove(a));
        assertEquals(List.of(), this.log);
        assertEquals(List.of(d), this.stack.views());
        assertCommands(List.of(), this.stack.init());
        assertEquals(List.of("D.onEnter"), this.log);
    }

    @Test
    void initReplayDoesNotCallbackViewsNotYetEntered() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        RecordingView c = view("C");
        RecordingView x = view("X");
        a.enter = () -> {
            this.stack.push(x);
            return Cmd.none();
        };
        this.stack.push(a);
        this.stack.push(b);
        this.stack.push(c);
        Cmd ignored = this.stack.init();
        assertEquals(List.of("A.onEnter", "X.onEnter", "A.onSuspend", "B.onEnter", "B.onSuspend", "C.onEnter",
                "C.onSuspend"), this.log);
        assertEquals(List.of(a, b, c, x), this.stack.views());

        // X was pushed by A's onEnter before B and C had their turn, so it is the top view; B and C
        // are entered below it and suspended at once, and X itself is never suspended.
        this.log.clear();
        assertSame(x, this.stack.pop());
        assertEquals(List.of("X.onExit", "C.onResume"), this.log);
        this.log.clear();
        assertSame(c, this.stack.pop());
        assertEquals(List.of("C.onExit", "B.onResume"), this.log);

        this.log.clear();
        ViewStack other = new ViewStack();
        RecordingView p = new RecordingView("P", this.log);
        RecordingView q = new RecordingView("Q", this.log);
        p.enter = () -> {
            assertSame(q, other.pop());
            return Cmd.none();
        };
        other.push(p);
        other.push(q);
        Cmd rest = other.init();
        assertEquals(List.of("P.onEnter"), this.log);
        assertEquals(List.of(p), other.views());
        assertCommands(List.of(), rest);
    }

    @Test
    void initReplayResumesBelowWhenUnenteredTopIsPoppedDuringSuspend() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        a.suspend = () -> {
            assertSame(b, this.stack.pop());
            return Cmd.none();
        };
        this.stack.push(a);
        this.stack.push(b);
        Cmd ignored = this.stack.init();
        assertEquals(List.of("A.onEnter", "A.onSuspend", "A.onResume"), this.log);
        assertEquals(List.of(a), this.stack.views());
        assertTrue(a.context().isTop());

        this.log.clear();
        a.suspend = Cmd::none;
        RecordingView c = view("C");
        this.stack.push(c);
        assertEquals(List.of("A.onSuspend", "C.onEnter"), this.log);
    }

    @Test
    void initTwiceThrows() {
        this.stack.push(view("A"));
        Cmd ignored = this.stack.init();
        assertIse("init was already called", this.stack::init);
        assertEquals(List.of("A.onEnter"), this.log);
    }

    @Test
    void updateBeforeInitThrows() {
        RecordingView a = view("A");
        this.stack.push(a);
        assertIse("init has not been called", () -> this.stack.update(KEY));
        assertEquals(List.of(), this.log);
    }

    @Test
    void reentrantUpdateThrows() {
        RecordingView a = view("A");
        a.handler = msg -> DispatchResult.consumed(this.stack.update(KEY));
        start(a);
        assertIse(DISPATCHING, () -> this.stack.update(new AppMsg("outer")));
        a.handler = msg -> DispatchResult.consumed(this.stack.init());
        assertIse(DISPATCHING, () -> this.stack.update(new AppMsg("outer")));
        a.handler = msg -> {
            this.stack.render(new ScreenBuffer(1, 1));
            return DispatchResult.consumed();
        };
        assertIse(DISPATCHING, () -> this.stack.update(new AppMsg("outer")));
        a.handler = msg -> DispatchResult.consumed();
        assertCommands(List.of(), this.stack.update(KEY));

        ViewStack other = new ViewStack();
        RecordingView b = new RecordingView("B", this.log);
        b.enter = other::init;
        other.push(b);
        assertIse(DISPATCHING, other::init);
        assertIse("init was already called", other::init);
    }

    @Test
    void pushSuspendsTopThenEnters() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        Cmd suspendA = marker("suspend A");
        Cmd enterB = marker("enter B");
        a.suspend = () -> suspendA;
        b.enter = () -> {
            assertTrue(this.stack.contains(b));
            assertSame(b, this.stack.top().orElseThrow());
            return enterB;
        };
        start(a);
        this.stack.push(b);
        assertEquals(List.of("A.onSuspend", "B.onEnter"), this.log);
        assertEquals(List.of(a, b), this.stack.views());
        assertEquals(2, this.stack.size());
        assertCommands(List.of(suspendA, enterB), this.stack.update(new AppMsg("next")));
        assertCommands(List.of(), this.stack.update(new AppMsg("again")));
    }

    @Test
    void pushSuspendThatNestsAPushAlsoSuspendsTheNestedTop() {
        RecordingView t = view("T");
        RecordingView z = view("Z");
        RecordingView n = view("N");
        t.suspend = () -> {
            this.stack.push(z);
            return Cmd.none();
        };
        start(t);
        this.stack.push(n);
        assertEquals(List.of("T.onSuspend", "Z.onEnter", "Z.onSuspend", "N.onEnter"), this.log);
        assertEquals(List.of(t, z, n), this.stack.views());
    }

    @Test
    void pushSuspendThatNestsPushThenPopResuspendsUncoveredTop() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        RecordingView c = view("C");
        // reacts only the first time onSuspend runs, so the re-suspend the fix triggers below
        // does not repeat the nested push/pop forever.
        boolean[] reacted = {false};
        a.suspend = () -> {
            if (!reacted[0]) {
                reacted[0] = true;
                this.stack.push(c);
                this.stack.pop();
            }
            return Cmd.none();
        };
        start(a);
        this.stack.push(b);
        assertEquals(
                List.of("A.onSuspend", "C.onEnter", "C.onExit", "A.onResume", "A.onSuspend", "B.onEnter"), this.log);
        assertEquals(List.of(a, b), this.stack.views());

        this.log.clear();
        assertSame(b, this.stack.pop());
        assertEquals(List.of("B.onExit", "A.onResume"), this.log);
    }

    @Test
    void pushDuplicateThrowsWithoutCallbacks() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        start(a, b);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> this.stack.push(a));
        assertEquals("view is already on the stack", e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> this.stack.push(b));
        assertEquals(List.of(), this.log);
        assertEquals(List.of(a, b), this.stack.views());
        ViewStack fresh = new ViewStack();
        fresh.push(a);
        assertThrows(IllegalArgumentException.class, () -> fresh.push(a));
    }

    @Test
    void popExitsThenResumes() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        Cmd exitB = marker("exit B");
        Cmd resumeA = marker("resume A");
        b.exit = () -> {
            assertFalse(this.stack.contains(b));
            assertFalse(b.context().isOnStack());
            return exitB;
        };
        a.resume = () -> {
            assertTrue(a.context().isTop());
            return resumeA;
        };
        start(a, b);
        assertSame(b, this.stack.pop());
        assertEquals(List.of("B.onExit", "A.onResume"), this.log);
        assertCommands(List.of(exitB, resumeA), this.stack.update(new AppMsg("next")));
    }

    @Test
    void popEmptyThrows() {
        assertIse("the view stack is empty", this.stack::pop);
        Cmd ignored = this.stack.init();
        assertIse("the view stack is empty", this.stack::pop);
    }

    @Test
    void replaceExitsAndEntersWithoutResume() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        RecordingView c = view("C");
        start(a, b);
        this.stack.replace(c);
        assertEquals(List.of("B.onExit", "C.onEnter"), this.log);
        assertEquals(List.of(a, c), this.stack.views());
        assertTrue(c.context().isTop());
    }

    @Test
    void replaceExitThatNestsAPushSuspendsTheNestedTop() {
        RecordingView p = view("P");
        RecordingView q = view("Q");
        RecordingView y = view("Y");
        RecordingView r = view("R");
        q.exit = () -> {
            this.stack.push(y);
            return Cmd.none();
        };
        start(p, q);
        this.stack.replace(r);
        assertEquals(List.of("Q.onExit", "Y.onEnter", "Y.onSuspend", "R.onEnter"), this.log);
        assertEquals(List.of(p, y, r), this.stack.views());
    }

    @Test
    void replaceExitThatNestsPushThenSelfPopResuspendsUncoveredBelow() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        RecordingView e = view("E");
        RecordingView d = view("D");
        b.exit = () -> {
            this.stack.push(e);
            return Cmd.none();
        };
        e.enter = () -> {
            this.stack.pop();
            return Cmd.none();
        };
        start(a, b);
        this.stack.replace(d);
        assertEquals(
                List.of("B.onExit", "E.onEnter", "E.onExit", "A.onResume", "A.onSuspend", "D.onEnter"), this.log);
        assertEquals(List.of(a, d), this.stack.views());

        this.log.clear();
        assertSame(d, this.stack.pop());
        assertEquals(List.of("D.onExit", "A.onResume"), this.log);
    }

    @Test
    void replaceThrowsAfterNestedExitAlreadyPlacedTheReplacementView() {
        RecordingView p = view("P");
        RecordingView q = view("Q");
        RecordingView r = view("R");
        q.exit = () -> {
            this.stack.push(r);
            return Cmd.none();
        };
        start(p, q);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> this.stack.replace(r));
        assertEquals("view is already on the stack", e.getMessage());
        assertEquals(List.of("Q.onExit", "R.onEnter", "R.onSuspend"), this.log);
        assertEquals(List.of(p, r), this.stack.views());
        assertTrue(r.context().isTop());
    }

    @Test
    void pushThrowsAfterNestedSuspendAlreadyPlacedThePushedView() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        a.suspend = () -> {
            this.stack.push(b);
            return Cmd.none();
        };
        start(a);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> this.stack.push(b));
        assertEquals("view is already on the stack", e.getMessage());
        assertEquals(List.of("A.onSuspend", "B.onEnter", "B.onSuspend"), this.log);
        assertEquals(List.of(a, b), this.stack.views());
        assertTrue(b.context().isTop());

        this.log.clear();
        assertSame(b, this.stack.pop());
        assertEquals(List.of("B.onExit", "A.onResume"), this.log);
    }

    @Test
    void replaceOnEmptyActsAsPush() {
        RecordingView a = view("A");
        assertSame(Cmd.quit(), this.stack.init());
        this.stack.replace(a);
        assertEquals(List.of("A.onEnter"), this.log);
        assertEquals(List.of(a), this.stack.views());
        assertCommands(List.of(), this.stack.update(new AppMsg("next")));
    }

    @Test
    void replaceWithCurrentTopThrows() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        start(a, b);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> this.stack.replace(b));
        assertEquals("view is already on the stack", e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> this.stack.replace(a));
        assertEquals(List.of(), this.log);
        assertEquals(List.of(a, b), this.stack.views());
    }

    @Test
    void removeMiddleViewExitsOnly() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        RecordingView c = view("C");
        start(a, b, c);
        assertTrue(this.stack.remove(b));
        assertEquals(List.of("B.onExit"), this.log);
        assertEquals(List.of(a, c), this.stack.views());
    }

    @Test
    void removeTopResumesNext() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        start(a, b);
        assertTrue(this.stack.remove(b));
        assertEquals(List.of("B.onExit", "A.onResume"), this.log);
        assertTrue(this.stack.remove(a));
        assertEquals(List.of("B.onExit", "A.onResume", "A.onExit"), this.log);
        assertCommands(List.of(Cmd.quit()), this.stack.update(new AppMsg("next")));
    }

    @Test
    void removeAbsentReturnsFalse() {
        RecordingView a = view("A");
        start(a);
        assertFalse(this.stack.remove(view("B")));
        assertEquals(List.of(), this.log);
        assertTrue(this.stack.remove(a));
        assertFalse(this.stack.remove(a));
    }

    @Test
    void repushingRemovedViewEntersAgain() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        start(a, b);
        ViewContext first = b.context();
        assertSame(b, this.stack.pop());
        this.stack.push(b);
        assertEquals(List.of("B.onExit", "A.onResume", "A.onSuspend", "B.onEnter"), this.log);
        assertFalse(first.isOnStack());
        assertTrue(b.context().isOnStack());
    }

    @Test
    void nestedPushFromOnEnter() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        RecordingView c = view("C");
        b.enter = () -> {
            this.stack.push(c);
            return Cmd.none();
        };
        start(a);
        this.stack.push(b);
        assertEquals(List.of("A.onSuspend", "B.onEnter", "B.onSuspend", "C.onEnter"), this.log);
        assertEquals(List.of(a, b, c), this.stack.views());
    }

    @Test
    void nestedChangesInOnExitSkipStaleResume() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        RecordingView c = view("C");
        RecordingView x = view("X");
        c.exit = () -> {
            this.stack.push(x);
            return Cmd.none();
        };
        start(a, b, c);
        assertSame(c, this.stack.pop());
        assertEquals(List.of("C.onExit", "X.onEnter"), this.log);
        assertEquals(List.of(a, b, x), this.stack.views());

        this.log.clear();
        x.exit = () -> {
            assertSame(b, this.stack.pop());
            return Cmd.none();
        };
        assertTrue(this.stack.remove(x));
        assertEquals(List.of("X.onExit", "B.onExit", "A.onResume"), this.log);
        assertEquals(List.of(a), this.stack.views());
    }

    @Test
    void callbackCommandsPrecedeHandlerCommand() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        Cmd exitB = marker("exit B");
        Cmd resumeA = marker("resume A");
        Cmd handled = marker("handled");
        b.exit = () -> exitB;
        a.resume = () -> resumeA;
        b.handler = msg -> {
            assertTrue(b.context().close());
            return DispatchResult.consumed(handled);
        };
        start(a, b);
        assertCommands(List.of(exitB, resumeA, handled), this.stack.update(KEY));
        assertEquals(List.of("B.handle", "B.onExit", "A.onResume"), this.log);
    }

    @Test
    void commandsFromOperationsOutsideUpdateAreReturnedByNextUpdate() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        Cmd enterB = marker("enter B");
        b.enter = () -> enterB;
        start(a);
        this.stack.push(b);
        assertCommands(List.of(enterB), this.stack.update(RESIZE));
        assertCommands(List.of(), this.stack.update(RESIZE));
    }

    @Test
    void nullCallbackResultThrows() {
        RecordingView a = view("A");
        a.enter = () -> null;
        this.stack.push(a);
        assertNpe("onEnter returned null", this.stack::init);

        ViewStack other = new ViewStack();
        RecordingView b = new RecordingView("B", this.log);
        RecordingView c = new RecordingView("C", this.log);
        other.push(b);
        Cmd ignored = other.init();
        b.suspend = () -> null;
        assertNpe("onSuspend returned null", () -> other.push(c));
        b.suspend = Cmd::none;
        other.push(c);
        b.resume = () -> null;
        assertNpe("onResume returned null", other::pop);
        c.exit = () -> null;
        other.push(c);
        assertNpe("onExit returned null", other::pop);
    }

    @Test
    void nullHandleResultThrows() {
        RecordingView a = view("A");
        a.handler = msg -> null;
        start(a);
        assertNpe("handle returned null", () -> this.stack.update(KEY));
        assertNpe("handle returned null", () -> this.stack.update(RESIZE));
        assertNpe("handle returned null", () -> this.stack.update(new AppMsg("x")));
        a.handler = msg -> DispatchResult.ignored();
        assertCommands(List.of(), this.stack.update(KEY));
    }

    @Test
    void keyStopsAtModalView() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        a.handler = msg -> DispatchResult.consumed(Cmd.quit());
        start(a, b);
        assertCommands(List.of(), this.stack.update(KEY));
        assertEquals(List.of("B.handle"), this.log);
    }

    @Test
    void keyPassesThroughIgnoringNonModalView() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        Cmd handled = marker("A handled");
        b.modal = false;
        a.handler = msg -> DispatchResult.consumed(handled);
        start(a, b);
        assertCommands(List.of(handled), this.stack.update(KEY));
        assertEquals(List.of("B.handle", "A.handle"), this.log);
        assertEquals(List.of(KEY), a.received);
    }

    @Test
    void keyChainStopsAtFirstModalBelowNonModalViews() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        RecordingView c = view("C");
        RecordingView d = view("D");
        c.modal = false;
        d.modal = false;
        start(a, b, c, d);
        assertCommands(List.of(), this.stack.update(KEY));
        assertEquals(List.of("D.handle", "C.handle", "B.handle"), this.log);
    }

    @Test
    void consumedStopsDelivery() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        Cmd handled = marker("B handled");
        b.modal = false;
        b.handler = msg -> DispatchResult.consumed(handled);
        start(a, b);
        assertCommands(List.of(handled), this.stack.update(KEY));
        assertEquals(List.of("B.handle"), this.log);
    }

    @Test
    void selfPoppingNonModalViewStillPassesKeyDown() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        b.modal = false;
        b.handler = msg -> {
            assertSame(b, this.stack.pop());
            return DispatchResult.ignored();
        };
        start(a, b);
        Cmd ignored = this.stack.update(KEY);
        assertEquals(List.of("B.handle", "B.onExit", "A.onResume", "A.handle"), this.log);
    }

    @Test
    void removedViewInSnapshotIsSkipped() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        RecordingView c = view("C");
        b.modal = false;
        c.modal = false;
        c.handler = msg -> {
            assertTrue(this.stack.remove(b));
            return DispatchResult.ignored();
        };
        start(a, b, c);
        Cmd ignored = this.stack.update(KEY);
        assertEquals(List.of("C.handle", "B.onExit", "A.handle"), this.log);
        assertEquals(List.of(), b.received);
    }

    @Test
    void reAddedViewIsSkipped() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        RecordingView c = view("C");
        b.modal = false;
        c.modal = false;
        c.handler = msg -> {
            assertTrue(this.stack.remove(b));
            this.stack.push(b);
            return DispatchResult.ignored();
        };
        start(a, b, c);
        Cmd ignored = this.stack.update(KEY);
        assertEquals(List.of("C.handle", "B.onExit", "C.onSuspend", "B.onEnter", "A.handle"), this.log);
        assertEquals(List.of(), b.received);
        assertEquals(List.of(a, c, b), this.stack.views());
    }

    @Test
    void pushedViewDoesNotReceiveCurrentMessage() {
        RecordingView a = view("A");
        RecordingView d = view("D");
        d.modal = false;
        a.handler = msg -> {
            if (!this.stack.contains(d)) {
                this.stack.push(d);
            }
            return DispatchResult.ignored();
        };
        start(a);
        Cmd ignored = this.stack.update(KEY);
        assertEquals(List.of("A.handle", "A.onSuspend", "D.onEnter"), this.log);
        assertEquals(List.of(), d.received);
        this.stack.pop();
        this.log.clear();
        ignored = this.stack.update(new AppMsg("app"));
        assertEquals(List.of("A.handle", "A.onSuspend", "D.onEnter"), this.log);
        assertEquals(List.of(), d.received);
        this.stack.pop();
        this.log.clear();
        ignored = this.stack.update(RESIZE);
        assertEquals(List.of("A.handle", "A.onSuspend", "D.onEnter"), this.log);
        assertEquals(List.of(), d.received);
    }

    @Test
    void pasteAndMouseRouteLikeKeys() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        RecordingView c = view("C");
        c.modal = false;
        start(a, b, c);
        Cmd ignored = this.stack.update(PASTE);
        assertEquals(List.of("C.handle", "B.handle"), this.log);
        this.log.clear();
        ignored = this.stack.update(MOUSE);
        assertEquals(List.of("C.handle", "B.handle"), this.log);
        assertEquals(List.of(PASTE, MOUSE), b.received);
        assertEquals(List.of(), a.received);
    }

    @Test
    void applicationMessageReachesCoveredView() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        Cmd handled = marker("A handled");
        a.handler = msg -> DispatchResult.consumed(handled);
        start(a, b);
        AppMsg msg = new AppMsg("result");
        assertCommands(List.of(handled), this.stack.update(msg));
        assertEquals(List.of("B.handle", "A.handle"), this.log);
        assertEquals(List.of(msg), a.received);
    }

    @Test
    void applicationMessageStopsAtFirstConsumer() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        RecordingView c = view("C");
        b.handler = msg -> DispatchResult.consumed();
        start(a, b, c);
        assertCommands(List.of(), this.stack.update(new AppMsg("x")));
        assertEquals(List.of("C.handle", "B.handle"), this.log);
        b.handler = msg -> DispatchResult.ignored();
        this.log.clear();
        assertCommands(List.of(), this.stack.update(new AppMsg("dropped")));
        assertEquals(List.of("C.handle", "B.handle", "A.handle"), this.log);
    }

    @Test
    void resizeReachesEveryViewAndUpdatesSize() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        List<String> sizes = new ArrayList<>();
        Cmd fromA = marker("A resized");
        Cmd fromB = marker("B resized");
        a.handler = msg -> {
            sizes.add(this.stack.columns() + "x" + this.stack.rows());
            return DispatchResult.consumed(fromA);
        };
        b.handler = msg -> DispatchResult.consumed(fromB);
        start(a, b);
        assertEquals(0, this.stack.columns());
        assertEquals(0, this.stack.rows());
        assertCommands(List.of(fromA, fromB), this.stack.update(RESIZE));
        assertEquals(List.of("A.handle", "B.handle"), this.log);
        assertEquals(List.of("80x24"), sizes);
        assertEquals(80, this.stack.columns());
        assertEquals(24, this.stack.rows());
        Cmd ignored = this.stack.update(new Msg.Input(new ResizeEvent(0, 0)));
        assertEquals(0, this.stack.columns());
        assertEquals(0, this.stack.rows());
    }

    @Test
    void closingLastViewEmitsQuitLast() {
        RecordingView a = view("A");
        Cmd exitA = marker("exit A");
        Cmd handled = marker("handled");
        a.mouse = MouseMode.ALL_MOTION;
        a.exit = () -> exitA;
        a.handler = msg -> {
            assertTrue(a.context().close());
            return DispatchResult.consumed(handled);
        };
        assertCommands(List.of(Cmd.mouseMode(MouseMode.ALL_MOTION)), start(a));
        assertCommands(List.of(exitA, handled, Cmd.mouseMode(MouseMode.OFF), Cmd.quit()), this.stack.update(KEY));

        ViewStack plain = new ViewStack();
        RecordingView b = new RecordingView("B", this.log);
        b.handler = msg -> {
            plain.pop();
            return DispatchResult.consumed();
        };
        plain.push(b);
        Cmd ignored = plain.init();
        assertSame(Cmd.quit(), plain.update(KEY));
    }

    @Test
    void mouseModeEmittedOnChangeOnly() {
        RecordingView home = view("Home");
        RecordingView dialog = view("Dialog");
        dialog.mouse = MouseMode.ALL_MOTION;
        dialog.opaque = false;
        assertCommands(List.of(), start(home));
        this.stack.push(dialog);
        assertCommands(List.of(Cmd.mouseMode(MouseMode.ALL_MOTION)), this.stack.update(new AppMsg("a")));
        assertCommands(List.of(), this.stack.update(new AppMsg("b")));
        assertCommands(List.of(), this.stack.update(KEY));
        this.stack.pop();
        assertCommands(List.of(Cmd.mouseMode(MouseMode.OFF)), this.stack.update(new AppMsg("c")));
        assertCommands(List.of(), this.stack.update(new AppMsg("d")));
    }

    @Test
    void mouseModeFollowsChangingDeclaration() {
        RecordingView a = view("A");
        start(a);
        a.mouse = MouseMode.BUTTONS;
        assertCommands(List.of(Cmd.mouseMode(MouseMode.BUTTONS)), this.stack.update(new AppMsg("a")));
        a.mouse = MouseMode.DRAG;
        assertCommands(List.of(Cmd.mouseMode(MouseMode.DRAG)), this.stack.update(new AppMsg("b")));
    }

    @Test
    void mouseModeIsMaxOverInputChain() {
        RecordingView home = view("Home");
        RecordingView toast = view("Toast");
        home.mouse = MouseMode.DRAG;
        toast.mouse = MouseMode.BUTTONS;
        toast.modal = false;
        assertCommands(List.of(Cmd.mouseMode(MouseMode.DRAG)), start(home, toast));
        toast.mouse = MouseMode.ALL_MOTION;
        assertCommands(List.of(Cmd.mouseMode(MouseMode.ALL_MOTION)), this.stack.update(new AppMsg("a")));
    }

    @Test
    void mouseModeBelowModalIgnored() {
        RecordingView base = view("Base");
        RecordingView modal = view("Modal");
        base.mouse = MouseMode.ALL_MOTION;
        assertCommands(List.of(), start(base, modal));
        ViewStack other = new ViewStack();
        RecordingView bottom = new RecordingView("Bottom", this.log);
        bottom.mouse = MouseMode.ALL_MOTION;
        other.push(bottom);
        assertCommands(List.of(Cmd.mouseMode(MouseMode.ALL_MOTION)), other.init());
        other.push(new RecordingView("Cover", this.log));
        assertCommands(List.of(Cmd.mouseMode(MouseMode.OFF)), other.update(new AppMsg("a")));
    }

    @Test
    void mouseModeResetToOffWhenEmpty() {
        RecordingView a = view("A");
        a.mouse = MouseMode.BUTTONS;
        start(a);
        this.stack.pop();
        assertCommands(List.of(Cmd.mouseMode(MouseMode.OFF), Cmd.quit()), this.stack.update(new AppMsg("a")));
        assertSame(Cmd.quit(), this.stack.update(new AppMsg("b")));
    }

    @Test
    void nullMouseModeThrows() {
        RecordingView a = view("A");
        a.mouse = null;
        this.stack.push(a);
        assertNpe("mouseMode returned null", this.stack::init);
        RecordingView c = view("C");
        ViewStack other = new ViewStack();
        other.push(c);
        Cmd ignored = other.init();
        c.mouse = null;
        assertNpe("mouseMode returned null", () -> other.update(KEY));
    }

    @Test
    void renderStartsAtTopmostOpaqueView() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        a.renderer = screen -> screen.putString(0, 0, "A", Style.DEFAULT);
        b.renderer = screen -> screen.putString(1, 0, "B", Style.DEFAULT);
        b.opaque = false;
        start(a, b);
        ScreenBuffer screen = new ScreenBuffer(3, 1);
        this.stack.render(screen);
        assertEquals("AB ", screen.toFrame().rowText(0));
        assertEquals(List.of("A.render", "B.render"), this.log);

        b.opaque = true;
        this.log.clear();
        ScreenBuffer covered = new ScreenBuffer(3, 1);
        this.stack.render(covered);
        assertEquals(" B ", covered.toFrame().rowText(0));
        assertEquals(List.of("B.render"), this.log);

        RecordingView c = view("C");
        c.opaque = false;
        c.renderer = screen2 -> screen2.putString(2, 0, "C", Style.DEFAULT);
        this.stack.push(c);
        this.log.clear();
        ScreenBuffer layered = new ScreenBuffer(3, 1);
        this.stack.render(layered);
        assertEquals(" BC", layered.toFrame().rowText(0));
        assertEquals(List.of("B.render", "C.render"), this.log);
    }

    @Test
    void renderAllWhenNoneOpaque() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        RecordingView c = view("C");
        a.opaque = false;
        b.opaque = false;
        c.opaque = false;
        a.renderer = screen -> screen.putString(0, 0, "aaa", Style.DEFAULT);
        b.renderer = screen -> screen.putString(1, 0, "b", Style.DEFAULT);
        c.renderer = screen -> screen.putString(2, 0, "c", Style.DEFAULT);
        start(a, b, c);
        ScreenBuffer screen = new ScreenBuffer(3, 1);
        this.stack.render(screen);
        assertEquals("abc", screen.toFrame().rowText(0));
        assertEquals(List.of("A.render", "B.render", "C.render"), this.log);
    }

    @Test
    void renderHidesCursorOfViewsOutsideInputChain() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        a.renderer = screen -> screen.setCursor(new Position(1, 0));
        b.opaque = false;
        start(a, b);
        ScreenBuffer screen = new ScreenBuffer(3, 1);
        this.stack.render(screen);
        assertEquals(Optional.empty(), screen.cursor());

        b.renderer = screen2 -> screen2.setCursor(new Position(2, 0));
        ScreenBuffer withTopCursor = new ScreenBuffer(3, 1);
        this.stack.render(withTopCursor);
        assertEquals(Optional.of(new Position(2, 0)), withTopCursor.cursor());
    }

    @Test
    void renderKeepsCursorOfNonModalChain() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        a.renderer = screen -> screen.setCursor(new Position(1, 0));
        b.opaque = false;
        b.modal = false;
        start(a, b);
        ScreenBuffer screen = new ScreenBuffer(3, 1);
        this.stack.render(screen);
        assertEquals(Optional.of(new Position(1, 0)), screen.cursor());
    }

    @Test
    void stackChangeDuringRenderThrows() {
        RecordingView a = view("A");
        RecordingView extra = view("Extra");
        start(a);
        ScreenBuffer screen = new ScreenBuffer(2, 1);
        a.renderer = s -> this.stack.push(extra);
        assertIse(RENDERING, () -> this.stack.render(screen));
        a.renderer = s -> this.stack.pop();
        assertIse(RENDERING, () -> this.stack.render(screen));
        a.renderer = s -> this.stack.replace(extra);
        assertIse(RENDERING, () -> this.stack.render(screen));
        a.renderer = s -> this.stack.remove(a);
        assertIse(RENDERING, () -> this.stack.render(screen));
        a.renderer = s -> a.context().close();
        assertIse(RENDERING, () -> this.stack.render(screen));
        a.renderer = s -> {
            final Cmd unused = this.stack.update(KEY);
        };
        assertIse(RENDERING, () -> this.stack.render(screen));
        a.renderer = s -> this.stack.render(s);
        assertIse("the view stack is already rendering", () -> this.stack.render(screen));
        assertEquals(List.of(a), this.stack.views());
        assertFalse(this.log.contains("A.onExit"));

        a.renderer = s -> {
            assertEquals(List.of(a), this.stack.views());
            assertSame(a, this.stack.top().orElseThrow());
            assertTrue(this.stack.contains(a));
            assertEquals(1, this.stack.size());
            assertTrue(a.context().isTop());
        };
        this.stack.render(screen);
        a.renderer = s -> { };
        this.stack.push(extra);
        assertEquals(List.of(a, extra), this.stack.views());

        ViewStack fresh = new ViewStack();
        RecordingView b = new RecordingView("B", this.log);
        b.renderer = s -> {
            final Cmd unused = fresh.init();
        };
        fresh.push(b);
        assertIse(RENDERING, () -> fresh.render(screen));
    }

    @Test
    void renderOnEmptyStackDrawsNothing() {
        ScreenBuffer screen = new ScreenBuffer(4, 2);
        this.stack.render(screen);
        assertEquals(Frame.blank(4, 2), screen.toFrame());
        Cmd ignored = this.stack.init();
        this.stack.render(screen);
        assertEquals(Frame.blank(4, 2), screen.toFrame());
    }

    @Test
    void renderOnZeroSizedBufferStillCallsViews() {
        RecordingView a = view("A");
        start(a);
        this.stack.render(new ScreenBuffer(0, 0));
        assertEquals(List.of("A.render"), this.log);
    }

    @Test
    void queriesReflectStack() {
        assertEquals(Optional.empty(), this.stack.top());
        assertTrue(this.stack.isEmpty());
        assertEquals(0, this.stack.size());
        RecordingView a = view("A");
        RecordingView b = view("B");
        this.stack.push(a);
        this.stack.push(b);
        assertSame(b, this.stack.top().orElseThrow());
        assertFalse(this.stack.isEmpty());
        assertEquals(2, this.stack.size());
        assertTrue(this.stack.contains(a));
        assertFalse(this.stack.contains(view("A")));
    }

    @Test
    void viewsSnapshotIsUnmodifiable() {
        RecordingView a = view("A");
        this.stack.push(a);
        List<View> views = this.stack.views();
        assertThrows(UnsupportedOperationException.class, () -> views.add(view("B")));
        assertThrows(UnsupportedOperationException.class, views::clear);
        this.stack.push(view("C"));
        assertEquals(List.of(a), views);
    }

    @Test
    void nullArgumentsThrow() {
        assertNpe("view", () -> this.stack.push(null));
        assertNpe("view", () -> this.stack.replace(null));
        assertNpe("view", () -> this.stack.remove(null));
        assertNpe("view", () -> this.stack.contains(null));
        assertNpe("screen", () -> this.stack.render(null));
        Cmd ignored = this.stack.init();
        assertNpe("msg", () -> this.stack.update(null));
    }

    @Test
    void failingOnSuspendLeavesStackUnchanged() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        a.suspend = () -> {
            throw new IllegalStateException("suspend failed");
        };
        start(a);
        assertIse("suspend failed", () -> this.stack.push(b));
        assertEquals(List.of(a), this.stack.views());
        assertEquals(List.of("A.onSuspend"), this.log);
        a.suspend = Cmd::none;
        a.handler = msg -> DispatchResult.consumed();
        assertCommands(List.of(), this.stack.update(KEY));
    }

    @Test
    void failingHandlerKeepsCollectedCommands() {
        RecordingView a = view("A");
        RecordingView b = view("B");
        Cmd exitB = marker("exit B");
        b.exit = () -> exitB;
        b.handler = msg -> {
            this.stack.pop();
            throw new IllegalStateException("handler failed");
        };
        start(a, b);
        assertIse("handler failed", () -> this.stack.update(KEY));
        a.handler = msg -> DispatchResult.consumed();
        assertCommands(List.of(exitB), this.stack.update(KEY));
    }
}

package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.view.RecordingTea.TestMsg;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers {@link TeaViewHost} driven through a real {@link ViewStack} on the test thread: the
 * lifecycle mapping, the deferral of callbacks that arrive while init runs, routing, closing, and
 * the addressing of command results, whose mapping functions the tests apply by hand.
 */
class TeaViewHostTest {

    @NotNull
    private static final String NOT_ON_STACK = "the view is not on a view stack";
    @NotNull
    private static final Msg KEY = new Msg.Input(new KeyEvent.CharKey('x', Modifiers.NONE));
    @NotNull
    private static final Msg RESIZE = new Msg.Input(new ResizeEvent(80, 24));
    @NotNull
    private static final Msg BUMP = new TestMsg.Bump();
    @NotNull
    private static final Msg CLOSE = new TestMsg.Close();
    @NotNull
    private static final Instant AT = Instant.ofEpochSecond(42);

    private record Unrelated(@NotNull String text) implements Msg {
    }

    @NotNull
    private final List<String> log = new ArrayList<>();
    @NotNull
    private final ViewStack stack = new ViewStack();

    @NotNull
    private RecordingTea tea(@NotNull final String name) {
        return new RecordingTea(name, this.log);
    }

    @NotNull
    private RecordingView view(@NotNull final String name) {
        return new RecordingView(name, this.log);
    }

    private void start(@NotNull final View... views) {
        for (View view : views) {
            this.stack.push(view);
        }
        Cmd ignored = this.stack.init();
        this.log.clear();
    }

    // SetMouseMode commands pass through the host unchanged and are compared by identity, so a
    // fresh instance serves as a marker whose position in a batch can be asserted.
    @NotNull
    private static Cmd marker() {
        return Cmd.mouseMode(MouseMode.BUTTONS);
    }

    // The stack batches the command a host returns as one element of its own batch, so nested
    // batches are flattened to assert the execution order.
    @NotNull
    private static List<Cmd> commands(@NotNull final Cmd command) {
        return switch (command) {
            case Cmd.None none -> List.of();
            case Cmd.Batch batch -> batch.commands().stream()
                    .flatMap(element -> commands(element).stream())
                    .toList();
            case Cmd.Run<?> run -> List.of(command);
            case Cmd.Tick tick -> List.of(command);
            case Cmd.Quit quit -> List.of(command);
            case Cmd.SetMouseMode mode -> List.of(command);
        };
    }

    @NotNull
    private static Cmd consumedCommand(@NotNull final DispatchResult result) {
        return assertInstanceOf(DispatchResult.Consumed.class, result).command();
    }

    @Nullable
    private static Msg fire(@NotNull final Cmd command) {
        return assertInstanceOf(Cmd.Tick.class, command).message().apply(AT);
    }

    @Nullable
    private static <T> Msg succeed(@NotNull final Cmd.Run<T> run) throws Exception {
        return run.onSuccess().apply(run.work().call());
    }

    @Nullable
    private static <T> Msg fail(@NotNull final Cmd.Run<T> run, @NotNull final Exception failure) {
        return run.onFailure().apply(failure);
    }

    @NotNull
    private static Cmd.Run<?> asRun(@NotNull final Cmd command) {
        return assertInstanceOf(Cmd.Run.class, command);
    }

    private static void assertIse(@NotNull final String message, @NotNull final Executable call) {
        IllegalStateException e = assertThrows(IllegalStateException.class, call);
        assertEquals(message, e.getMessage());
    }

    private static void assertNpe(@NotNull final String message, @NotNull final Executable call) {
        NullPointerException e = assertThrows(NullPointerException.class, call);
        assertEquals(message, e.getMessage());
    }

    @Test
    void constructorRejectsNull() {
        assertNpe("tea", () -> new TeaViewHost<Integer, TestMsg>(null));
    }

    @Test
    void modelEmptyBeforeEnter() {
        RecordingTea tea = tea("T");
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        assertEquals(Optional.empty(), host.model());
        assertEquals(List.of(), this.log);
    }

    @Test
    void pushAfterInitCallsInitWithContext() {
        RecordingView below = view("A");
        start(below);
        RecordingTea tea = tea("T");
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        this.stack.push(host);
        assertEquals(List.of("A.onSuspend", "T.init"), this.log);
        ViewContext context = tea.context();
        assertSame(host, context.view());
        assertSame(this.stack, context.stack());
        assertTrue(context.isOnStack());
        assertEquals(Optional.of(0), host.model());
    }

    @Test
    void pushBeforeStackInitDefersInit() {
        RecordingTea tea = tea("T");
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        this.stack.push(host);
        assertEquals(List.of(), this.log);
        assertEquals(Optional.empty(), host.model());
        Cmd ignored = this.stack.init();
        assertEquals(List.of("T.init"), this.log);
        assertEquals(Optional.of(0), host.model());
    }

    @Test
    void initCommandReturnedFromStackAddressed() {
        RecordingTea tea = tea("T");
        Cmd tick = Cmd.tick(Duration.ofMillis(5), TestMsg.Tick::new);
        tea.init = context -> TeaView.Next.of(10, tick);
        this.stack.push(new TeaViewHost<>(tea));
        Cmd result = this.stack.init();

        Cmd.Tick addressed = assertInstanceOf(Cmd.Tick.class, result);
        assertNotSame(tick, addressed);
        assertEquals(Duration.ofMillis(5), addressed.delay());
        assertFalse(addressed.aligned());
        Msg envelope = fire(addressed);
        assertNotNull(envelope);
        assertFalse(envelope instanceof TestMsg);

        Cmd ignored = this.stack.update(envelope);
        assertEquals(List.of(new TestMsg.Tick(AT)), tea.routed);
        assertEquals(List.of(new TestMsg.Tick(AT)), tea.updated);
    }

    @Test
    void onSuspendAndOnResumeReachTea() {
        RecordingTea tea = tea("T");
        tea.suspend = model -> TeaView.Next.of(model + 10);
        tea.resume = model -> TeaView.Next.of(model + 1);
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        this.stack.push(view("B"));
        assertEquals(List.of("T.onSuspend:0", "B.onEnter"), this.log);
        assertEquals(Optional.of(10), host.model());

        View unusedPopped = this.stack.pop();
        assertEquals(List.of("T.onSuspend:0", "B.onEnter", "B.onExit", "T.onResume:10"), this.log);
        assertEquals(Optional.of(11), host.model());
    }

    @Test
    void suspendAndResumeCommandsAddressed() {
        RecordingTea tea = tea("T");
        Cmd suspendMarker = marker();
        tea.suspend = model -> TeaView.Next.of(model, suspendMarker);
        tea.resume = model -> TeaView.Next.of(model, Cmd.tick(Duration.ZERO, at -> new TestMsg.Loaded("resumed")));
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        this.stack.push(view("B"));
        View unusedPopped = this.stack.pop();
        List<Cmd> collected = commands(this.stack.update(new Unrelated("flush")));
        assertEquals(2, collected.size(), "commands " + collected);
        assertSame(suspendMarker, collected.get(0));
        Msg envelope = fire(collected.get(1));
        assertFalse(envelope instanceof TestMsg);

        Cmd ignored = this.stack.update(envelope);
        assertEquals(List.of(new Unrelated("flush"), new TestMsg.Loaded("resumed")), tea.routed);
    }

    @Test
    void onSuspendReturningNullThrows() {
        RecordingTea tea = tea("T");
        tea.suspend = model -> null;
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        assertNpe("onSuspend returned null", () -> this.stack.push(view("B")));
        assertEquals(Optional.of(0), host.model());
    }

    @Test
    void onResumeReturningNullThrows() {
        RecordingTea tea = tea("T");
        tea.resume = model -> null;
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);
        this.stack.push(view("B"));

        assertNpe("onResume returned null", this.stack::pop);
        assertEquals(Optional.of(0), host.model());
    }

    @Test
    void onExitReceivesFinalModel() {
        RecordingTea tea = tea("T");
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(view("A"), host);
        Cmd ignored = this.stack.update(BUMP);
        this.log.clear();

        View popped = this.stack.pop();
        assertSame(host, popped);
        assertEquals(List.of("T.onExit:1", "A.onResume"), this.log);
    }

    @Test
    void modelKeptAfterExit() {
        RecordingTea tea = tea("T");
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);
        Cmd unusedFirst = this.stack.update(BUMP);
        Cmd unusedSecond = this.stack.update(BUMP);

        View unusedPopped = this.stack.pop();
        assertTrue(this.stack.isEmpty());
        assertEquals(Optional.of(2), host.model());
    }

    @Test
    void onExitReturningNullThrows() {
        RecordingTea tea = tea("T");
        tea.exit = model -> null;
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(view("A"), host);

        assertNpe("onExit returned null", this.stack::pop);
    }

    @Test
    void modelResetOnRepush() {
        RecordingTea tea = tea("T");
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(view("A"), host);
        Cmd ignored = this.stack.update(BUMP);
        View unusedPopped = this.stack.pop();
        assertEquals(Optional.of(1), host.model());

        List<Optional<Integer>> seenDuringInit = new ArrayList<>();
        tea.init = context -> {
            seenDuringInit.add(host.model());
            return TeaView.Next.of(5);
        };
        this.stack.push(host);
        assertEquals(List.of(Optional.<Integer>empty()), seenDuringInit);
        assertEquals(Optional.of(5), host.model());
    }

    @Test
    void initReturningNullThrowsAndLeavesNoModel() {
        RecordingView below = view("A");
        start(below);
        RecordingTea tea = tea("T");
        tea.init = context -> null;
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);

        assertNpe("init returned null", () -> this.stack.push(host));
        assertEquals(Optional.empty(), host.model());
        assertTrue(this.stack.contains(host));
        assertIse(NOT_ON_STACK, () -> host.handle(KEY));

        ScreenBuffer screen = new ScreenBuffer(2, 1);
        host.render(screen);
        assertEquals(Cell.BLANK, screen.get(0, 0));

        this.log.clear();
        assertTrue(this.stack.remove(host));
        assertEquals(List.of("A.onResume"), this.log);

        tea.init = context -> TeaView.Next.of(3);
        this.stack.push(host);
        assertEquals(Optional.of(3), host.model());
    }

    @Test
    void initThrowingPropagatesAndLeavesNoModel() {
        start(view("A"));
        RecordingTea tea = tea("T");
        IllegalArgumentException boom = new IllegalArgumentException("boom");
        tea.init = context -> {
            throw boom;
        };
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);

        assertSame(boom, assertThrows(IllegalArgumentException.class, () -> this.stack.push(host)));
        assertEquals(Optional.empty(), host.model());
        this.log.clear();
        this.stack.push(view("B"));
        assertEquals(List.of("B.onEnter"), this.log);
    }

    @Test
    void onExitThrowingLeavesHostReadyForRepush() {
        RecordingView below = view("A");
        RecordingTea tea = tea("T");
        IllegalStateException boom = new IllegalStateException("exitboom");
        tea.exit = model -> {
            throw boom;
        };
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(below, host);

        assertSame(boom, assertThrows(IllegalStateException.class, this.stack::pop));
        assertFalse(this.stack.contains(host));
        assertEquals(Optional.of(0), host.model());

        tea.exit = model -> Cmd.none();
        this.stack.push(host);
        assertTrue(this.stack.contains(host));
        assertEquals(Optional.of(0), host.model());
    }

    @Test
    void onEnterTwiceWithoutExitThrows() {
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea("T"));
        start(host);
        ViewStack other = new ViewStack();
        Cmd ignored = other.init();

        assertIse("the view is already on a view stack", () -> other.push(host));
        assertEquals(Optional.of(0), host.model());
    }

    @Test
    void firstStackKeepsWorkingWhenRejectingStackIsDiscarded() {
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea("T"));
        start(host);
        ViewStack other = new ViewStack();
        Cmd ignored = other.init();
        assertIse("the view is already on a view stack", () -> other.push(host));
        this.log.clear();

        Cmd result = this.stack.update(BUMP);
        assertSame(Cmd.none(), result);
        assertEquals(List.of("T.route:0", "T.update:0"), this.log);
        assertEquals(Optional.of(1), host.model());
        assertSame(host, this.stack.pop());
        assertEquals(List.of("T.route:0", "T.update:0", "T.onExit:1"), this.log);
    }

    @Test
    void directCallsOffStackThrow() {
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea("T"));
        assertIse(NOT_ON_STACK, () -> host.handle(KEY));
        assertIse(NOT_ON_STACK, host::onSuspend);
        assertIse(NOT_ON_STACK, host::onResume);
        assertIse(NOT_ON_STACK, host::onExit);
        assertEquals(List.of(), this.log);
    }

    @Test
    void directCallsAfterExitThrow() {
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea("T"));
        start(view("A"), host);
        View unusedPopped = this.stack.pop();
        this.log.clear();

        assertIse(NOT_ON_STACK, () -> host.handle(KEY));
        assertIse(NOT_ON_STACK, host::onSuspend);
        assertIse(NOT_ON_STACK, host::onResume);
        assertIse(NOT_ON_STACK, host::onExit);
        assertEquals(List.of(), this.log);
    }

    @Test
    void onEnterRejectsNullContext() {
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea("T"));
        assertNpe("context", () -> host.onEnter(null));
    }

    @Test
    void initPushingViewDefersOnSuspendUntilModelExists() {
        RecordingTea tea = tea("T");
        RecordingView child = view("B");
        Cmd initMarker = marker();
        Cmd suspendMarker = marker();
        Cmd childMarker = marker();
        child.enter = () -> childMarker;
        tea.init = context -> {
            context.stack().push(child);
            return TeaView.Next.of(7, initMarker);
        };
        tea.suspend = model -> TeaView.Next.of(model + 1, suspendMarker);
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        this.stack.push(host);

        List<Cmd> collected = commands(this.stack.init());
        assertEquals(List.of("T.init", "B.onEnter", "T.onSuspend:7"), this.log);
        assertEquals(3, collected.size(), "commands " + collected);
        assertSame(childMarker, collected.get(0));
        assertSame(initMarker, collected.get(1));
        assertSame(suspendMarker, collected.get(2));
        assertEquals(Optional.of(8), host.model());
        assertEquals(List.of(host, child), this.stack.views());
    }

    @Test
    void onSuspendReturningNullDuringInitThrows() {
        RecordingTea tea = tea("T");
        RecordingView child = view("B");
        tea.init = context -> {
            context.stack().push(child);
            return TeaView.Next.of(7);
        };
        tea.suspend = model -> null;
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        this.stack.push(host);

        assertNpe("onSuspend returned null", this.stack::init);
    }

    @Test
    void onExitReturningNullDuringInitThrows() {
        RecordingTea tea = tea("T");
        RecordingView child = view("B");
        tea.init = context -> {
            context.stack().push(child);
            context.close();
            return TeaView.Next.of(3);
        };
        tea.exit = model -> null;
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        this.stack.push(host);

        assertNpe("onExit returned null", this.stack::init);
    }

    @Test
    void initPushingViewAndClosingViaNextAfterSuspendHook() {
        RecordingTea tea = tea("T");
        RecordingView child = view("B");
        tea.init = context -> {
            context.stack().push(child);
            return TeaView.Next.closing(5);
        };
        tea.suspend = model -> TeaView.Next.of(model + 1);
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        this.stack.push(host);

        Cmd ignored = this.stack.init();
        assertEquals(List.of("T.init", "B.onEnter", "T.onSuspend:5", "T.onExit:6"), this.log);
        assertEquals(List.of(child), this.stack.views());
        assertFalse(this.stack.contains(host));
    }

    @Test
    void initPushThenChildClosesCancelsSuspend() {
        RecordingTea tea = tea("T");
        RecordingView child = view("B");
        child.enter = () -> {
            child.context().close();
            return Cmd.none();
        };
        tea.init = context -> {
            context.stack().push(child);
            return TeaView.Next.of(7);
        };
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(view("A"));

        this.stack.push(host);
        assertEquals(List.of("A.onSuspend", "T.init", "B.onEnter", "B.onExit"), this.log);
        assertEquals(Optional.of(7), host.model());
        assertEquals(Optional.of(host), this.stack.top());
    }

    @Test
    void initClosingViaContextCallsOnExitAfterInit() {
        RecordingTea tea = tea("T");
        RecordingView child = view("B");
        Cmd initMarker = marker();
        Cmd exitMarker = marker();
        tea.init = context -> {
            context.stack().push(child);
            context.close();
            return TeaView.Next.closing(3, initMarker);
        };
        tea.exit = model -> exitMarker;
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        this.stack.push(host);

        List<Cmd> collected = commands(this.stack.init());
        assertEquals(List.of("T.init", "B.onEnter", "T.onExit:3"), this.log);
        assertEquals(2, collected.size(), "commands " + collected);
        assertSame(initMarker, collected.get(0));
        assertSame(exitMarker, collected.get(1));
        assertEquals(List.of(child), this.stack.views());
        assertEquals(Optional.of(3), host.model());
        assertIse(NOT_ON_STACK, host::onExit);
    }

    @Test
    void initClosingViaContextDropsResultsOfItsCommands() {
        RecordingTea tea = tea("T");
        tea.init = context -> {
            context.close();
            return TeaView.Next.of(3, Cmd.tick(Duration.ZERO, at -> new TestMsg.Loaded("init")));
        };
        tea.exit = model -> Cmd.tick(Duration.ZERO, at -> new TestMsg.Loaded("exit"));
        RecordingView below = view("A");
        start(below);

        this.stack.push(new TeaViewHost<>(tea));
        List<Cmd> collected = commands(this.stack.update(new Unrelated("flush")));
        assertEquals(2, collected.size(), "commands " + collected);
        this.log.clear();
        for (Cmd command : collected) {
            Cmd ignored = this.stack.update(fire(command));
        }
        assertEquals(List.of("A.handle", "A.handle"), this.log);
        assertEquals(List.of(), tea.routed);
    }

    @Test
    void initNextClosingClosesAfterEnter() {
        RecordingView below = view("A");
        start(below);
        RecordingTea tea = tea("T");
        Cmd initMarker = marker();
        Cmd exitMarker = marker();
        tea.init = context -> TeaView.Next.closing(4, initMarker);
        tea.exit = model -> exitMarker;
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);

        this.stack.push(host);
        assertEquals(List.of("A.onSuspend", "T.init", "T.onExit:4", "A.onResume"), this.log);
        assertFalse(this.stack.contains(host));
        List<Cmd> collected = commands(this.stack.update(new Unrelated("flush")));
        assertEquals(2, collected.size(), "commands " + collected);
        assertSame(exitMarker, collected.get(0));
        assertSame(initMarker, collected.get(1));
    }

    @Test
    void initPushingViewAndClosingThroughSuspendHook() {
        RecordingTea tea = tea("T");
        RecordingView child = view("B");
        tea.init = context -> {
            context.stack().push(child);
            return TeaView.Next.of(1);
        };
        tea.suspend = model -> TeaView.Next.closing(model + 1);
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        this.stack.push(host);

        Cmd ignored = this.stack.init();
        assertEquals(List.of("T.init", "B.onEnter", "T.onSuspend:1", "T.onExit:2"), this.log);
        assertEquals(List.of(child), this.stack.views());
    }

    @Test
    void repushFromOwnInitThrows() {
        RecordingTea tea = tea("T");
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        tea.init = context -> {
            context.close();
            context.stack().push(host);
            return TeaView.Next.of(1);
        };
        start(view("A"));

        assertIse("the view is already on a view stack", () -> this.stack.push(host));
        assertEquals(Optional.empty(), host.model());
    }

    @Test
    void handleFromInsideInitThrows() {
        RecordingTea tea = tea("T");
        List<Throwable> failures = new ArrayList<>();
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        tea.init = context -> {
            failures.add(assertThrows(IllegalStateException.class, () -> host.handle(KEY)));
            return TeaView.Next.of(0);
        };
        start(host);

        assertEquals(1, failures.size());
        assertEquals(NOT_ON_STACK, failures.getFirst().getMessage());
    }

    @Test
    void ownMessageUpdatesModel() {
        RecordingTea tea = tea("T");
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        Cmd result = this.stack.update(BUMP);
        assertSame(Cmd.none(), result);
        assertEquals(List.of("T.route:0", "T.update:0"), this.log);
        assertEquals(List.of(BUMP), tea.updated);
        assertEquals(Optional.of(1), host.model());
    }

    @Test
    void ignoredInputPassesToViewBelowWhenNonModal() {
        RecordingView below = view("A");
        below.handler = msg -> DispatchResult.consumed();
        RecordingTea tea = tea("T");
        tea.modal = false;
        start(below, new TeaViewHost<>(tea));

        Cmd ignored = this.stack.update(KEY);
        assertEquals(List.of("T.route:0", "A.handle"), this.log);
        assertEquals(List.of(KEY), below.received);
    }

    @Test
    void modalHostSwallowsNothingItIgnores() {
        RecordingView below = view("A");
        below.handler = msg -> DispatchResult.consumed();
        RecordingTea tea = tea("T");
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(below, host);

        assertEquals(DispatchResult.ignored(), host.handle(KEY));
        this.log.clear();
        Cmd ignored = this.stack.update(KEY);
        assertEquals(List.of("T.route:0"), this.log);
        assertEquals(List.of(), below.received);
    }

    @Test
    void ignoredApplicationMessageReachesViewBelow() {
        RecordingView below = view("A");
        below.handler = msg -> DispatchResult.consumed();
        RecordingTea tea = tea("T");
        start(below, new TeaViewHost<>(tea));

        Unrelated posted = new Unrelated("posted");
        Cmd ignored = this.stack.update(posted);
        assertEquals(List.of("T.route:0", "A.handle"), this.log);
        assertEquals(List.of(posted), below.received);
    }

    @Test
    void handledRouteReturnsAddressedCommandWithoutUpdate() {
        RecordingTea tea = tea("T");
        Cmd tick = Cmd.tick(Duration.ZERO, at -> new TestMsg.Loaded("handled"));
        tea.router = (model, msg) -> msg instanceof TestMsg own
                ? TeaView.Route.update(own)
                : TeaView.Route.handled(tick);
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        Cmd result = consumedCommand(host.handle(KEY));
        assertNotSame(tick, result);
        assertEquals(List.of("T.route:0"), this.log);
        assertEquals(Optional.of(0), host.model());

        Msg envelope = fire(result);
        assertFalse(envelope instanceof TestMsg);
        Cmd ignored = this.stack.update(envelope);
        assertEquals(List.of(new TestMsg.Loaded("handled")), tea.updated);
        assertEquals(Optional.of(1), host.model());
    }

    @Test
    void routeFromDispatchResultConsumesWithoutUpdate() {
        RecordingTea tea = tea("T");
        Keymap<Supplier<Cmd>> keymap = new Keymap<Supplier<Cmd>>()
                .bind(new KeyEvent.CharKey('x', Modifiers.NONE), "quit", Cmd::quit);
        tea.router = (model, msg) -> msg instanceof Msg.Input(KeyEvent key)
                ? TeaView.Route.from(Keymap.dispatch(keymap, key))
                : TeaView.Route.from(DispatchResult.ignored());
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        assertSame(Cmd.quit(), consumedCommand(host.handle(KEY)));
        assertEquals(DispatchResult.ignored(), host.handle(RESIZE));
        assertEquals(List.of(), tea.updated);
        assertEquals(Optional.of(0), host.model());
    }

    @Test
    void routeNullThrows() {
        RecordingTea tea = tea("T");
        tea.router = (model, msg) -> null;
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        assertNpe("route returned null", () -> this.stack.update(BUMP));
        assertEquals(Optional.of(0), host.model());
        assertEquals(List.of(), tea.updated);
    }

    @Test
    void updateNullThrows() {
        RecordingTea tea = tea("T");
        tea.updater = (model, msg) -> null;
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        assertNpe("update returned null", () -> this.stack.update(BUMP));
        assertEquals(Optional.of(0), host.model());
    }

    @Test
    void updateThrowingKeepsModel() {
        RecordingTea tea = tea("T");
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);
        Cmd ignored = this.stack.update(BUMP);

        IllegalStateException boom = new IllegalStateException("boom");
        tea.updater = (model, msg) -> {
            throw boom;
        };
        assertSame(boom, assertThrows(IllegalStateException.class, () -> this.stack.update(BUMP)));
        assertEquals(Optional.of(1), host.model());
    }

    @Test
    void closingUpdateWhoseOnExitThrowsStoresTheClosingModel() {
        RecordingView below = view("A");
        RecordingTea tea = tea("T");
        tea.updater = (model, msg) -> TeaView.Next.closing(model + 5);
        IllegalStateException boom = new IllegalStateException("exit boom");
        tea.exit = model -> {
            throw boom;
        };
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(below, host);

        assertSame(boom, assertThrows(IllegalStateException.class, () -> this.stack.update(BUMP)));
        assertEquals(Optional.of(5), host.model());
    }

    @Test
    void resizeReachesRoute() {
        RecordingTea tea = tea("T");
        start(new TeaViewHost<>(tea));

        Cmd result = this.stack.update(RESIZE);
        assertSame(Cmd.none(), result);
        assertEquals(List.of(RESIZE), tea.routed);
        assertEquals(List.of(), tea.updated);
    }

    @Test
    void handleRejectsNull() {
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea("T"));
        start(host);
        assertNpe("msg", () -> host.handle(null));
    }

    @Test
    void updateSeesModelChangedByRouteSuspension() {
        RecordingTea tea = tea("T");
        tea.suspend = model -> TeaView.Next.of(model + 100);
        tea.router = (model, msg) -> {
            if (msg instanceof TestMsg own) {
                tea.context().stack().push(view("B"));
                return TeaView.Route.update(own);
            }
            return TeaView.Route.ignore();
        };
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        Cmd ignored = this.stack.update(BUMP);
        assertEquals(List.of("T.route:0", "T.onSuspend:0", "B.onEnter", "T.update:100"), this.log);
        assertEquals(Optional.of(101), host.model());
    }

    @Test
    void runResultReachesOnlyProducingHost() throws Exception {
        RecordingTea lower = tea("L");
        RecordingTea upper = tea("U");
        lower.updater = (model, msg) -> TeaView.Next.of(model + 1,
                Cmd.run(() -> "done", TestMsg.Loaded::new, failure -> new TestMsg.Loaded("failed")));
        TeaViewHost<Integer, TestMsg> lowerHost = new TeaViewHost<>(lower);
        TeaViewHost<Integer, TestMsg> upperHost = new TeaViewHost<>(upper);
        start(lowerHost);
        Cmd run = this.stack.update(BUMP);
        this.stack.push(upperHost);
        this.log.clear();

        Msg envelope = succeed(asRun(run));
        Cmd ignored = this.stack.update(envelope);
        assertEquals(List.of("L.route:1", "L.update:1"), this.log);
        assertEquals(List.of(), upper.routed);
        assertEquals(List.of(BUMP, new TestMsg.Loaded("done")), lower.updated);
        assertEquals(Optional.of(0), upperHost.model());
        assertEquals(Optional.of(2), lowerHost.model());
        assertEquals(DispatchResult.ignored(), upperHost.handle(envelope));
    }

    @Test
    void runFailureMappingAddressed() {
        RecordingTea tea = tea("T");
        tea.updater = (model, msg) -> TeaView.Next.of(model + 1,
                Cmd.run(() -> "unused", TestMsg.Loaded::new, failure -> new TestMsg.Loaded(failure.getMessage())));
        start(new TeaViewHost<>(tea));
        Cmd run = this.stack.update(BUMP);

        Msg envelope = fail(asRun(run), new IOException("disk full"));
        assertFalse(envelope instanceof TestMsg);
        Cmd ignored = this.stack.update(envelope);
        assertEquals(List.of(BUMP, new TestMsg.Loaded("disk full")), tea.updated);
    }

    @Test
    void tickMessageAddressedAndAlignedKept() {
        RecordingTea tea = tea("T");
        Cmd every = Cmd.every(Duration.ofMillis(80), TestMsg.Tick::new);
        tea.updater = (model, msg) -> TeaView.Next.of(model + 1, every);
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        Cmd.Tick addressed = assertInstanceOf(Cmd.Tick.class, consumedCommand(host.handle(BUMP)));
        assertNotSame(every, addressed);
        assertEquals(Duration.ofMillis(80), addressed.delay());
        assertTrue(addressed.aligned());

        Msg envelope = fire(addressed);
        assertFalse(envelope instanceof TestMsg);
        Cmd ignored = this.stack.update(envelope);
        assertEquals(List.of(BUMP, new TestMsg.Tick(AT)), tea.updated);
    }

    @Test
    void batchAddressedInOrder() throws Exception {
        RecordingTea tea = tea("T");
        Cmd tick = Cmd.tick(Duration.ofMillis(3), at -> new TestMsg.Loaded("tick"));
        Cmd run = Cmd.run(() -> "run", TestMsg.Loaded::new, failure -> new TestMsg.Loaded("failed"));
        Cmd batch = new Cmd.Batch(List.of(tick, Cmd.none(), run));
        tea.updater = (model, msg) -> msg instanceof TestMsg.Bump
                ? TeaView.Next.of(model, batch)
                : TeaView.Next.of(model);
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        Cmd.Batch addressed = assertInstanceOf(Cmd.Batch.class, consumedCommand(host.handle(BUMP)));
        assertEquals(2, addressed.commands().size());
        Cmd.Tick first = assertInstanceOf(Cmd.Tick.class, addressed.commands().get(0));
        Cmd.Run<?> second = asRun(addressed.commands().get(1));
        assertNotSame(tick, first);
        assertNotSame(run, second);
        assertEquals(Duration.ofMillis(3), first.delay());

        Cmd unusedIgnoredTick = this.stack.update(fire(first));
        Cmd unusedIgnoredRun = this.stack.update(succeed(second));
        assertEquals(List.of(BUMP, new TestMsg.Loaded("tick"), new TestMsg.Loaded("run")), tea.updated);
    }

    @Test
    void nestedBatchAddressed() throws Exception {
        RecordingTea tea = tea("T");
        Cmd tick = Cmd.tick(Duration.ZERO, at -> new TestMsg.Loaded("outer"));
        Cmd run = Cmd.run(() -> "inner", TestMsg.Loaded::new, failure -> new TestMsg.Loaded("failed"));
        Cmd nested = new Cmd.Batch(List.of(tick, new Cmd.Batch(List.of(run, Cmd.quit()))));
        tea.updater = (model, msg) -> msg instanceof TestMsg.Bump
                ? TeaView.Next.of(model, nested)
                : TeaView.Next.of(model);
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        Cmd.Batch outer = assertInstanceOf(Cmd.Batch.class, consumedCommand(host.handle(BUMP)));
        assertEquals(2, outer.commands().size());
        Cmd.Batch inner = assertInstanceOf(Cmd.Batch.class, outer.commands().get(1));
        assertEquals(2, inner.commands().size());
        assertSame(Cmd.quit(), inner.commands().get(1));

        Cmd unusedIgnoredTick = this.stack.update(fire(outer.commands().get(0)));
        Cmd unusedIgnoredRun = this.stack.update(succeed(asRun(inner.commands().get(0))));
        assertEquals(List.of(BUMP, new TestMsg.Loaded("outer"), new TestMsg.Loaded("inner")), tea.updated);
    }

    @Test
    void nestedBatchOfOnlyNoneCollapses() {
        RecordingTea tea = tea("T");
        Cmd marker = marker();
        Cmd nested = new Cmd.Batch(List.of(marker, new Cmd.Batch(List.of(Cmd.none(), Cmd.none()))));
        tea.updater = (model, msg) -> TeaView.Next.of(model, nested);
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        assertSame(marker, consumedCommand(host.handle(BUMP)));
    }

    @Test
    void runWorkInstancePreserved() {
        RecordingTea tea = tea("T");
        Callable<String> work = () -> "work";
        tea.updater = (model, msg) -> TeaView.Next.of(model, Cmd.run(work, TestMsg.Loaded::new, failure -> null));
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        Cmd.Run<?> addressed = asRun(consumedCommand(host.handle(BUMP)));
        assertSame(work, addressed.work());
    }

    @Test
    void quitAndMouseModeReturnedAsIs() {
        RecordingTea tea = tea("T");
        Cmd mouse = Cmd.mouseMode(MouseMode.DRAG);
        tea.updater = (model, msg) -> TeaView.Next.of(model, msg instanceof TestMsg.Bump ? Cmd.quit() : mouse);
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        assertSame(Cmd.quit(), consumedCommand(host.handle(BUMP)));
        assertSame(mouse, consumedCommand(host.handle(new TestMsg.Loaded("mouse"))));
    }

    @Test
    void noneReturnedAsIs() {
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea("T"));
        start(host);
        assertSame(Cmd.none(), consumedCommand(host.handle(BUMP)));
    }

    @Test
    void staleResultAfterCloseIsDropped() {
        RecordingView below = view("A");
        RecordingTea tea = tea("T");
        tea.updater = (model, msg) -> TeaView.Next.of(model + 1, Cmd.every(Duration.ofMillis(10), TestMsg.Tick::new));
        start(below, new TeaViewHost<>(tea));
        Cmd tick = this.stack.update(BUMP);
        View unusedPopped = this.stack.pop();
        this.log.clear();

        Msg envelope = fire(tick);
        Cmd result = this.stack.update(envelope);
        assertSame(Cmd.none(), result);
        assertEquals(List.of("A.handle"), this.log);
        assertEquals(List.of(BUMP), tea.routed);
        assertEquals(List.of(BUMP), tea.updated);
    }

    @Test
    void staleResultAfterRepushIsIgnored() {
        RecordingView below = view("A");
        RecordingTea tea = tea("T");
        tea.updater = (model, msg) -> TeaView.Next.of(model + 1, Cmd.tick(Duration.ZERO, TestMsg.Tick::new));
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(below, host);
        Cmd tick = this.stack.update(BUMP);
        View unusedPopped = this.stack.pop();
        this.stack.push(host);
        this.log.clear();

        Msg envelope = fire(tick);
        assertEquals(DispatchResult.ignored(), host.handle(envelope));
        Cmd result = this.stack.update(envelope);
        assertSame(Cmd.none(), result);
        assertEquals(List.of("A.handle"), this.log);
        assertEquals(List.of(BUMP), tea.routed);
        assertEquals(Optional.of(0), host.model());
    }

    @Test
    void mappingReturningNullYieldsNull() throws Exception {
        RecordingTea tea = tea("T");
        tea.updater = (model, msg) -> TeaView.Next.of(model, Cmd.batch(
                Cmd.run(() -> "value", value -> null, failure -> null),
                Cmd.tick(Duration.ZERO, at -> null)));
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        Cmd.Batch batch = assertInstanceOf(Cmd.Batch.class, consumedCommand(host.handle(BUMP)));
        Cmd.Run<?> run = asRun(batch.commands().get(0));
        assertNull(succeed(run));
        assertNull(fail(run, new IOException("failed")));
        assertNull(fire(batch.commands().get(1)));
    }

    @Test
    void mappingThrowingPropagates() {
        RecordingTea tea = tea("T");
        IllegalArgumentException boom = new IllegalArgumentException("boom");
        tea.updater = (model, msg) -> TeaView.Next.of(model, Cmd.batch(
                Cmd.run(() -> "value", value -> {
                    throw boom;
                }, failure -> {
                    throw boom;
                }),
                Cmd.tick(Duration.ZERO, at -> {
                    throw boom;
                })));
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(host);

        Cmd.Batch batch = assertInstanceOf(Cmd.Batch.class, consumedCommand(host.handle(BUMP)));
        Cmd.Run<?> run = asRun(batch.commands().get(0));
        assertSame(boom, assertThrows(IllegalArgumentException.class, () -> succeed(run)));
        assertSame(boom, assertThrows(IllegalArgumentException.class, () -> fail(run, new IOException("x"))));
        assertSame(boom, assertThrows(IllegalArgumentException.class, () -> fire(batch.commands().get(1))));
    }

    @Test
    void unaddressedMessageRoutedAsIs() {
        RecordingTea tea = tea("T");
        start(new TeaViewHost<>(tea));
        TestMsg.Loaded posted = new TestMsg.Loaded("posted");

        Cmd ignored = this.stack.update(posted);
        assertEquals(1, tea.routed.size());
        assertSame(posted, tea.routed.getFirst());
        assertSame(posted, tea.updated.getFirst());
    }

    @Test
    void resultMappedToInputReachesOnlyProducingHost() {
        RecordingView below = view("A");
        RecordingTea upper = tea("U");
        upper.modal = false;
        RecordingTea lower = tea("L");
        lower.updater = (model, msg) -> TeaView.Next.of(model, Cmd.tick(Duration.ZERO, at -> KEY));
        lower.router = (model, msg) -> msg instanceof TestMsg own
                ? TeaView.Route.update(own)
                : TeaView.Route.handled(Cmd.none());
        TeaViewHost<Integer, TestMsg> lowerHost = new TeaViewHost<>(lower);
        start(below, lowerHost);
        Cmd tick = this.stack.update(BUMP);
        this.stack.push(new TeaViewHost<>(upper));
        this.log.clear();

        Cmd ignored = this.stack.update(fire(tick));
        assertEquals(List.of("L.route:0"), this.log);
        assertEquals(List.of(BUMP, KEY), lower.routed);
        assertEquals(List.of(), upper.routed);
        assertEquals(List.of(), below.received);
    }

    @Test
    void onExitCommandResultsDropped() {
        RecordingView below = view("A");
        RecordingTea tea = tea("T");
        tea.exit = model -> Cmd.tick(Duration.ZERO, at -> new TestMsg.Loaded("bye"));
        start(below, new TeaViewHost<>(tea));
        View unusedPopped = this.stack.pop();
        Cmd exit = this.stack.update(new Unrelated("flush"));
        this.log.clear();

        Cmd.Tick tick = assertInstanceOf(Cmd.Tick.class, exit);
        Cmd result = this.stack.update(fire(tick));
        assertSame(Cmd.none(), result);
        assertEquals(List.of("A.handle"), this.log);
        assertEquals(List.of(), tea.routed);
    }

    @Test
    void updateClosingRemovesViewAndCallsOnExit() {
        RecordingView below = view("A");
        RecordingTea tea = tea("T");
        tea.updater = (model, msg) -> msg instanceof TestMsg.Close
                ? TeaView.Next.closing(model + 1)
                : TeaView.Next.of(model + 1);
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(below, host);

        Cmd ignored = this.stack.update(CLOSE);
        assertEquals(List.of("T.route:0", "T.update:0", "T.onExit:1", "A.onResume"), this.log);
        assertFalse(this.stack.contains(host));
        assertEquals(Optional.of(1), host.model());
    }

    @Test
    void closingCommandOrderAfterOnExitAndResume() {
        RecordingView below = view("A");
        Cmd resumeMarker = marker();
        below.resume = () -> resumeMarker;
        RecordingTea tea = tea("T");
        Cmd updateMarker = marker();
        Cmd exitMarker = marker();
        tea.updater = (model, msg) -> TeaView.Next.closing(model, updateMarker);
        tea.exit = model -> exitMarker;
        start(below, new TeaViewHost<>(tea));

        List<Cmd> collected = commands(this.stack.update(CLOSE));
        assertEquals(3, collected.size(), "commands " + collected);
        assertSame(exitMarker, collected.get(0));
        assertSame(resumeMarker, collected.get(1));
        assertSame(updateMarker, collected.get(2));
    }

    @Test
    void closingCommandResultsDropped() {
        RecordingView below = view("A");
        RecordingTea tea = tea("T");
        tea.updater = (model, msg) ->
                TeaView.Next.closing(model, Cmd.tick(Duration.ZERO, at -> new TestMsg.Loaded("x")));
        start(below, new TeaViewHost<>(tea));

        Cmd tick = this.stack.update(CLOSE);
        this.log.clear();
        Cmd result = this.stack.update(fire(tick));
        assertSame(Cmd.none(), result);
        assertEquals(List.of("A.handle"), this.log);
        assertEquals(List.of(CLOSE), tea.routed);
    }

    @Test
    void closingCoveredViewDoesNotResumeTop() {
        RecordingTea tea = tea("T");
        tea.updater = (model, msg) -> TeaView.Next.closing(model + 5);
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        RecordingView top = view("B");
        top.modal = false;
        start(host, top);

        Cmd ignored = this.stack.update(CLOSE);
        assertEquals(List.of("B.handle", "T.route:0", "T.update:0", "T.onExit:5"), this.log);
        assertEquals(List.of(top), this.stack.views());
    }

    @Test
    void closingFromSuspendHookRemovesView() {
        RecordingTea tea = tea("T");
        tea.suspend = model -> TeaView.Next.closing(model + 1);
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        RecordingView below = view("A");
        start(below, host);

        RecordingView child = view("B");
        this.stack.push(child);
        assertEquals(List.of("T.onSuspend:0", "T.onExit:1", "A.onResume", "A.onSuspend", "B.onEnter"), this.log);
        assertEquals(List.of(below, child), this.stack.views());
        assertEquals(Optional.of(1), host.model());
    }

    @Test
    void routeClosingSkipsUpdate() {
        RecordingView below = view("A");
        RecordingTea tea = tea("T");
        tea.router = (model, msg) -> {
            tea.context().close();
            return msg instanceof TestMsg own ? TeaView.Route.update(own) : TeaView.Route.ignore();
        };
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(below, host);

        DispatchResult result = host.handle(BUMP);
        assertSame(Cmd.none(), consumedCommand(result));
        assertEquals(List.of("T.route:0", "T.onExit:0", "A.onResume"), this.log);
        assertEquals(List.of(), tea.updated);
        assertEquals(Optional.of(0), host.model());
    }

    @Test
    void routeClosingAndRepushingSkipsUpdate() {
        RecordingView below = view("A");
        RecordingTea tea = tea("T");
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        tea.router = (model, msg) -> {
            tea.context().close();
            this.stack.push(host);
            return msg instanceof TestMsg own ? TeaView.Route.update(own) : TeaView.Route.ignore();
        };
        start(below, host);

        DispatchResult result = host.handle(BUMP);
        assertSame(Cmd.none(), consumedCommand(result));
        assertEquals(List.of(), tea.updated);
        assertEquals(Optional.of(0), host.model());
    }

    @Test
    void routeClosingHandledCommandAddressedToEndedStay() {
        RecordingView below = view("A");
        RecordingTea tea = tea("T");
        Cmd tick = Cmd.tick(Duration.ZERO, at -> new TestMsg.Loaded("late"));
        tea.router = (model, msg) -> {
            tea.context().close();
            return TeaView.Route.handled(tick);
        };
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(below, host);

        Cmd addressed = this.stack.update(KEY);
        assertNotSame(tick, addressed);
        this.log.clear();
        Cmd result = this.stack.update(fire(addressed));
        assertSame(Cmd.none(), result);
        assertEquals(List.of("A.handle"), this.log);
        assertEquals(List.of(KEY), tea.routed);
    }

    @Test
    void renderBeforeEnterDrawsNothing() {
        RecordingTea tea = tea("T");
        tea.renderer = (model, screen) -> screen.putString(0, 0, "x", Style.DEFAULT);
        tea.modal = false;
        tea.opaque = false;
        tea.mouse = MouseMode.DRAG;
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        this.stack.push(host);

        ScreenBuffer screen = new ScreenBuffer(2, 1);
        this.stack.render(screen);
        assertEquals(Cell.BLANK, screen.get(0, 0));
        assertEquals(List.of(), this.log);
        assertFalse(host.isModal());
        assertFalse(host.isOpaque());
        assertSame(MouseMode.DRAG, host.mouseMode());
    }

    @Test
    void renderDelegatesModel() {
        RecordingTea tea = tea("T");
        tea.init = context -> TeaView.Next.of(7);
        tea.renderer = (model, screen) -> screen.putString(0, 0, "m" + model, Style.DEFAULT);
        start(new TeaViewHost<>(tea));

        ScreenBuffer screen = new ScreenBuffer(3, 1);
        this.stack.render(screen);
        assertEquals(new Cell("m", Style.DEFAULT), screen.get(0, 0));
        assertEquals(new Cell("7", Style.DEFAULT), screen.get(1, 0));
        assertEquals(Cell.BLANK, screen.get(2, 0));
        assertEquals(List.of("T.render:7"), this.log);
    }

    @Test
    void renderAfterExitUsesLastModel() {
        RecordingTea tea = tea("T");
        tea.renderer = (model, screen) -> screen.putString(0, 0, String.valueOf(model), Style.DEFAULT);
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        start(view("A"), host);
        Cmd unusedFirst = this.stack.update(BUMP);
        Cmd unusedSecond = this.stack.update(BUMP);
        View unusedPopped = this.stack.pop();
        this.log.clear();

        ScreenBuffer screen = new ScreenBuffer(1, 1);
        host.render(screen);
        assertEquals(new Cell("2", Style.DEFAULT), screen.get(0, 0));
        assertEquals(List.of("T.render:2"), this.log);
    }

    @Test
    void renderRejectsNull() {
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea("T"));
        assertNpe("screen", () -> host.render(null));
    }

    @Test
    void propertiesDelegated() {
        RecordingTea tea = tea("T");
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        assertTrue(host.isModal());
        assertTrue(host.isOpaque());
        assertSame(MouseMode.OFF, host.mouseMode());

        tea.modal = false;
        tea.opaque = false;
        tea.mouse = MouseMode.BUTTONS;
        assertFalse(host.isModal());
        assertFalse(host.isOpaque());
        assertSame(MouseMode.BUTTONS, host.mouseMode());
    }

    @Test
    void mouseModeNullThrows() {
        RecordingTea tea = tea("T");
        tea.mouse = null;
        TeaViewHost<Integer, TestMsg> host = new TeaViewHost<>(tea);
        assertNpe("mouseMode returned null", host::mouseMode);
    }

    @Test
    void stackEmitsMouseModeFromTea() {
        RecordingTea tea = tea("T");
        tea.mouse = MouseMode.ALL_MOTION;
        this.stack.push(new TeaViewHost<>(tea));

        assertEquals(Cmd.mouseMode(MouseMode.ALL_MOTION), this.stack.init());
    }
}

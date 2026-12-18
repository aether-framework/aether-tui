package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.ScreenBuffer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers the value types nested in {@link TeaView} and the interface's default methods.
 */
class TeaViewTest {

    private sealed interface CounterMsg extends Msg {

        record Increment() implements CounterMsg {
        }

        record Decrement() implements CounterMsg {
        }
    }

    private static final class Minimal implements TeaView<String, CounterMsg> {

        @Override
        @NotNull
        public Next<String> init(@NotNull final ViewContext context) {
            return Next.of("start");
        }

        @Override
        @NotNull
        public Route<CounterMsg> route(@NotNull final String model, @NotNull final Msg msg) {
            return Route.ignore();
        }

        @Override
        @NotNull
        public Next<String> update(@NotNull final String model, @NotNull final CounterMsg msg) {
            return Next.of(model);
        }

        @Override
        public void render(@NotNull final String model, @NotNull final ScreenBuffer screen) {
        }
    }

    private static void assertNpe(@NotNull final String message, @NotNull final Executable call) {
        NullPointerException e = assertThrows(NullPointerException.class, call);
        assertEquals(message, e.getMessage());
    }

    @Test
    void nextOfHasNoneAndNoClose() {
        TeaView.Next<String> next = TeaView.Next.of("model");
        assertEquals("model", next.model());
        assertSame(Cmd.none(), next.command());
        assertFalse(next.closeView());
        assertEquals(new TeaView.Next<>("model", Cmd.none(), false), next);
    }

    @Test
    void nextOfWithCommand() {
        Cmd quit = Cmd.quit();
        TeaView.Next<Integer> next = TeaView.Next.of(3, quit);
        assertEquals(3, next.model());
        assertSame(quit, next.command());
        assertFalse(next.closeView());
    }

    @Test
    void nextClosingSetsCloseView() {
        TeaView.Next<String> next = TeaView.Next.closing("final");
        assertEquals("final", next.model());
        assertSame(Cmd.none(), next.command());
        assertTrue(next.closeView());
    }

    @Test
    void nextClosingWithCommand() {
        Cmd tick = Cmd.tick(Duration.ofMillis(5), at -> new CounterMsg.Increment());
        TeaView.Next<String> next = TeaView.Next.closing("final", tick);
        assertEquals("final", next.model());
        assertSame(tick, next.command());
        assertTrue(next.closeView());
    }

    @Test
    void nextFactoriesReturnNewInstances() {
        assertNotSame(TeaView.Next.of("a"), TeaView.Next.of("a"));
        assertNotSame(TeaView.Next.closing("a"), TeaView.Next.closing("a"));
    }

    @SuppressWarnings("NullArgumentForNonNullParameter")
    @Test
    void nextRejectsNullModel() {
        assertNpe("model", () -> TeaView.Next.of(null));
        assertNpe("model", () -> TeaView.Next.of(null, Cmd.none()));
        assertNpe("model", () -> TeaView.Next.closing(null));
        assertNpe("model", () -> TeaView.Next.closing(null, Cmd.none()));
        assertNpe("model", () -> new TeaView.Next<>(null, Cmd.none(), false));
        assertNpe("model", () -> new TeaView.Next<>(null, null, false));
    }

    @Test
    void nextRejectsNullCommand() {
        assertNpe("command", () -> TeaView.Next.of("model", null));
        assertNpe("command", () -> TeaView.Next.closing("model", null));
        assertNpe("command", () -> new TeaView.Next<>("model", null, true));
    }

    @Test
    void routeUpdateCarriesMessage() {
        CounterMsg.Increment increment = new CounterMsg.Increment();
        TeaView.Route<CounterMsg> route = TeaView.Route.update(increment);
        assertInstanceOf(TeaView.Route.Update.class, route);
        TeaView.Route.Update<CounterMsg> update = (TeaView.Route.Update<CounterMsg>) route;
        assertSame(increment, update.message());
        assertEquals(new TeaView.Route.Update<>(new CounterMsg.Increment()), route);
    }

    @SuppressWarnings("NullArgumentForNonNullParameter")
    @Test
    void routeUpdateRejectsNull() {
        assertNpe("message", () -> TeaView.Route.update(null));
        assertNpe("message", () -> new TeaView.Route.Update<CounterMsg>(null));
    }

    @Test
    void routeHandledCarriesCommand() {
        Cmd quit = Cmd.quit();
        TeaView.Route<CounterMsg> route = TeaView.Route.handled(quit);
        assertInstanceOf(TeaView.Route.Handled.class, route);
        TeaView.Route.Handled<CounterMsg> handled = (TeaView.Route.Handled<CounterMsg>) route;
        assertSame(quit, handled.command());
    }

    @Test
    void routeHandledRejectsNull() {
        assertNpe("command", () -> TeaView.Route.handled(null));
        assertNpe("command", () -> new TeaView.Route.Handled<CounterMsg>(null));
    }

    @Test
    void routeIgnoreInstancesAreEqual() {
        TeaView.Route<CounterMsg> first = TeaView.Route.ignore();
        TeaView.Route<CounterMsg> second = TeaView.Route.ignore();
        assertInstanceOf(TeaView.Route.Ignore.class, first);
        assertNotSame(first, second);
        assertEquals(first, second);
        assertEquals(new TeaView.Route.Ignore<CounterMsg>(), first);
    }

    @Test
    void routeCasesSwitchExhaustively() {
        TeaView.Route<CounterMsg> route = TeaView.Route.update(new CounterMsg.Decrement());
        String outcome = switch (route) {
            case TeaView.Route.Update<CounterMsg>(CounterMsg message) -> "update " + message;
            case TeaView.Route.Handled<CounterMsg>(Cmd command) -> "handled " + command;
            case TeaView.Route.Ignore<CounterMsg> ignore -> "ignore";
        };
        assertEquals("update Decrement[]", outcome);
    }

    @Test
    void routeFromConsumedIsHandledWithSameCommand() {
        Cmd quit = Cmd.quit();
        TeaView.Route<CounterMsg> route = TeaView.Route.from(DispatchResult.consumed(quit));
        assertInstanceOf(TeaView.Route.Handled.class, route);
        TeaView.Route.Handled<CounterMsg> handled = (TeaView.Route.Handled<CounterMsg>) route;
        assertSame(quit, handled.command());
    }

    @Test
    void routeFromConsumedWithoutCommandIsHandledNone() {
        TeaView.Route<CounterMsg> route = TeaView.Route.from(DispatchResult.consumed());
        assertInstanceOf(TeaView.Route.Handled.class, route);
        TeaView.Route.Handled<CounterMsg> handled = (TeaView.Route.Handled<CounterMsg>) route;
        assertSame(Cmd.none(), handled.command());
    }

    @Test
    void routeFromIgnoredIsIgnore() {
        TeaView.Route<CounterMsg> route = TeaView.Route.from(DispatchResult.ignored());
        assertEquals(new TeaView.Route.Ignore<CounterMsg>(), route);
    }

    @Test
    void routeFromRejectsNull() {
        assertNpe("result", () -> TeaView.Route.from(null));
    }

    @Test
    void defaultHooksReturnModelUnchanged() {
        Minimal view = new Minimal();
        assertEquals(new TeaView.Next<>("m", Cmd.none(), false), view.onSuspend("m"));
        assertEquals(new TeaView.Next<>("m", Cmd.none(), false), view.onResume("m"));
        assertSame(Cmd.none(), view.onExit("m"));
    }

    @Test
    void defaultPropertiesAreModalOpaqueMouseOff() {
        Minimal view = new Minimal();
        assertTrue(view.isModal());
        assertTrue(view.isOpaque());
        assertSame(MouseMode.OFF, view.mouseMode());
    }

    @Test
    void keymapRouteIdiomCompiles() {
        Keymap<CounterMsg> keymap = new Keymap<CounterMsg>()
                .bind(new KeyEvent.CharKey('+', Modifiers.NONE), "increment", new CounterMsg.Increment());
        KeyEvent plus = new KeyEvent.CharKey('+', Modifiers.NONE);
        KeyEvent minus = new KeyEvent.CharKey('-', Modifiers.NONE);

        TeaView.Route<CounterMsg> hit =
                keymap.actionFor(plus).map(TeaView.Route::update).orElseGet(TeaView.Route::ignore);
        TeaView.Route<CounterMsg> miss =
                keymap.actionFor(minus).map(TeaView.Route::update).orElseGet(TeaView.Route::ignore);

        assertEquals(new TeaView.Route.Update<CounterMsg>(new CounterMsg.Increment()), hit);
        assertEquals(new TeaView.Route.Ignore<CounterMsg>(), miss);
    }
}

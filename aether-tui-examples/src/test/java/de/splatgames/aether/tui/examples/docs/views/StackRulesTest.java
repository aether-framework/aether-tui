package de.splatgames.aether.tui.examples.docs.views;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rules of the view stack that the pages state, with views that write down each call. */
final class StackRulesTest {

    private record Result(String text) implements Msg {
    }

    private static final Msg KEY = new Msg.Input(new KeyEvent.CharKey('x', Modifiers.NONE));

    private final List<String> calls = new ArrayList<>();
    private final ViewStack stack = new ViewStack();

    private final class Recorder implements View {

        private final String name;
        private final boolean modal;
        private final boolean opaque;
        private final boolean consumes;

        private Recorder(String name, boolean modal, boolean opaque, boolean consumes) {
            this.name = name;
            this.modal = modal;
            this.opaque = opaque;
            this.consumes = consumes;
        }

        private Cmd note(String call) {
            calls.add(name + "." + call);
            return Cmd.none();
        }

        @Override
        public Cmd onEnter(ViewContext context) {
            return note("onEnter");
        }

        @Override
        public Cmd onExit() {
            return note("onExit");
        }

        @Override
        public Cmd onSuspend() {
            return note("onSuspend");
        }

        @Override
        public Cmd onResume() {
            return note("onResume");
        }

        @Override
        public boolean isModal() {
            return modal;
        }

        @Override
        public boolean isOpaque() {
            return opaque;
        }

        @Override
        public DispatchResult handle(Msg msg) {
            return consumes ? DispatchResult.consumed(note("handle"))
                    : ignore();
        }

        private DispatchResult ignore() {
            note("handle");
            return DispatchResult.ignored();
        }

        @Override
        public void render(ScreenBuffer screen) {
            screen.putString(0, stack.views().indexOf(this), name, Theme.dark().baseStyle());
        }
    }

    private Recorder view(String name) {
        return new Recorder(name, true, true, false);
    }

    private List<String> callsOf(Runnable action) {
        calls.clear();
        action.run();
        return List.copyOf(calls);
    }

    private Cmd send(Msg msg) {
        return stack.update(msg);
    }

    @Test
    void callbacksInOrder() {
        Recorder list = view("list");
        Recorder settings = view("settings");
        Recorder about = view("about");
        stack.push(list);
        assertEquals(List.of("list.onEnter"), callsOf(() -> assertEquals(Cmd.none(), stack.init())));
        assertEquals(List.of("list.onSuspend", "settings.onEnter"), callsOf(() -> stack.push(settings)));
        assertEquals(List.of("settings.onExit", "about.onEnter"), callsOf(() -> stack.replace(about)));
        assertEquals(List.of("about.onExit", "list.onResume"), callsOf(stack::pop));
        stack.push(settings);
        assertEquals(List.of("list.onExit"), callsOf(() -> assertTrue(stack.remove(list))));
        assertFalse(stack.remove(list));
        stack.pop();
        assertInstanceOf(Cmd.Quit.class, send(KEY));
        assertEquals("the view stack is empty",
                assertThrows(IllegalStateException.class, stack::pop).getMessage());
    }

    @Test
    void aViewCanBeOnTheStackOnce() {
        Recorder list = view("list");
        stack.push(list);
        assertEquals("view is already on the stack",
                assertThrows(IllegalArgumentException.class, () -> stack.push(list)).getMessage());
    }

    @Test
    void aModalViewEndsTheWayOfAKeyButNotOfAResult() {
        stack.push(view("list"));
        stack.push(view("dialog"));
        assertEquals(Cmd.none(), stack.init());
        assertEquals(List.of("dialog.handle"), callsOf(() -> assertEquals(Cmd.none(), send(KEY))));
        assertEquals(List.of("dialog.handle", "list.handle"),
                callsOf(() -> assertEquals(Cmd.none(), send(new Result("loaded")))));
        assertEquals(List.of("list.handle", "dialog.handle"),
                callsOf(() -> assertEquals(Cmd.none(), send(new Msg.Input(new ResizeEvent(80, 24))))));
    }

    @Test
    void aViewPushedLaterGetsNoResizeEventButCanAskForTheSize() {
        List<Integer> columns = new ArrayList<>();
        final class Asking implements View {
            @Override
            public Cmd onEnter(ViewContext context) {
                columns.add(context.columns());
                return Cmd.none();
            }

            @Override
            public DispatchResult handle(Msg msg) {
                calls.add("asking.handle");
                return DispatchResult.ignored();
            }

            @Override
            public void render(ScreenBuffer screen) {
            }
        }
        stack.push(new Asking());
        assertEquals(Cmd.none(), stack.init());
        assertEquals(List.of("asking.handle"),
                callsOf(() -> assertEquals(Cmd.none(), send(new Msg.Input(new ResizeEvent(80, 24))))));
        assertEquals(List.of(), callsOf(() -> stack.push(new Asking())));
        assertEquals(List.of(0, 80), columns);
    }

    @Test
    void quittingDoesNotCallOnExit() {
        stack.push(new View() {
            @Override
            public DispatchResult handle(Msg msg) {
                return DispatchResult.consumed(Cmd.quit());
            }

            @Override
            public Cmd onExit() {
                calls.add("onExit");
                return Cmd.none();
            }

            @Override
            public void render(ScreenBuffer screen) {
            }
        });
        try (ProgramRun run = ProgramRun.start(stack, 10, 3)) {
            run.type("x");
            run.awaitEnd();
        }
        assertEquals(List.of(), calls);
    }

    @Test
    void aKeyPassesAViewThatIsNotModalAndIgnoresIt() {
        stack.push(view("list"));
        stack.push(new Recorder("notice", false, false, false));
        assertEquals(Cmd.none(), stack.init());
        assertEquals(List.of("notice.handle", "list.handle"),
                callsOf(() -> assertEquals(Cmd.none(), send(KEY))));
    }

    @Test
    void theFirstViewThatConsumesEndsTheWay() {
        stack.push(view("list"));
        stack.push(new Recorder("notice", false, false, true));
        assertEquals(Cmd.none(), stack.init());
        assertEquals(List.of("notice.handle"), callsOf(() -> assertEquals(Cmd.none(), send(KEY))));
        assertEquals(List.of("notice.handle"),
                callsOf(() -> assertEquals(Cmd.none(), send(new Result("loaded")))));
    }

    @Test
    void anOpaqueViewHidesWhatIsBehindIt() {
        stack.push(view("list"));
        stack.push(view("dialog"));
        assertEquals("\ndialog\n", Screens.draw(10, 3, stack::render));
        stack.pop();
        stack.push(new Recorder("notice", true, false, false));
        assertEquals("list\nnotice\n", Screens.draw(10, 3, stack::render));
    }

    @Test
    void theStackDoesNotChangeWhileItDraws() {
        View view = new View() {
            @Override
            public DispatchResult handle(Msg msg) {
                return DispatchResult.ignored();
            }

            @Override
            public void render(ScreenBuffer screen) {
                stack.push(view("late"));
            }
        };
        stack.push(view);
        assertEquals("the view stack must not change while rendering",
                assertThrows(IllegalStateException.class, () -> Screens.draw(10, 3, stack::render)).getMessage());
    }
}

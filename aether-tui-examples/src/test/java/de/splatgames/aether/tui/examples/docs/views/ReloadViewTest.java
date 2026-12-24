package de.splatgames.aether.tui.examples.docs.views;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.examples.docs.views.ReloadView.Event;
import de.splatgames.aether.tui.examples.docs.views.ReloadView.Model;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.TeaView.Next;
import de.splatgames.aether.tui.view.TeaView.Route;
import de.splatgames.aether.tui.view.TeaViewHost;
import de.splatgames.aether.tui.view.ViewStack;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ReloadViewTest {

    // @start region="write-a-view-with-an-immutable-model-test"
    @Test
    void aFailureKeepsTheTasks() {
        ReloadView view = new ReloadView(List::of);
        Model loading = new Model(List.of("Buy milk"), true, "");

        Next<Model> next = view.update(loading, new Event.Failed("no file"));

        assertEquals(new Model(List.of("Buy milk"), false, "no file"),
                next.model());
        assertEquals(Cmd.none(), next.command());
    }
    // @end

    @Test
    void aSecondReloadWaitsForTheFirst() {
        ReloadView view = new ReloadView(List::of);
        Model loading = new Model(List.of(), true, "");
        assertEquals(Next.of(loading), view.update(loading, new Event.Reload()));
        assertInstanceOf(Cmd.Run.class,
                view.update(new Model(List.of(), false, ""), new Event.Reload()).command());
        assertTrue(view.update(loading, new Event.Close()).closeView());
        assertEquals(Route.handled(Cmd.quit()),
                view.route(loading, new Msg.Input(new KeyEvent.CharKey('c', Modifiers.CONTROL))));
        assertInstanceOf(Route.Ignore.class, view.route(loading, new TasksView.Loaded(List.of())));
    }

    // @start region="write-a-view-with-an-immutable-model-host"
    private static ViewStack stackWith(ReloadView view) {
        ViewStack stack = new ViewStack();
        stack.push(new TeaViewHost<>(view));
        return stack;
    }
    // @end

    @Test
    void theFailureReachesTheScreen() throws IOException {
        AtomicBoolean broken = new AtomicBoolean();
        ReloadView view = new ReloadView(() -> {
            if (broken.get()) {
                throw new IOException("no file");
            }
            return List.of("Buy milk");
        });
        try (ProgramRun run = ProgramRun.start(stackWith(view), 30, 4)) {
            run.await("Buy milk");
            broken.set(true);
            run.type("r");
            assertEquals(Screens.expected("views/reload-failed.txt"), run.await("no file"));
            run.type("q");
            run.awaitEnd();
        }
    }

    @Test
    void aResultGoesOnlyToTheViewThatAskedForIt() {
        TeaViewHost<Model, Event> first = new TeaViewHost<>(new ReloadView(List::of));
        TeaViewHost<Model, Event> second = new TeaViewHost<>(new ReloadView(List::of));
        ViewStack stack = new ViewStack();
        stack.push(first);
        stack.push(second);
        Cmd.Batch both = assertInstanceOf(Cmd.Batch.class, stack.init());
        Msg result = loaded(assertInstanceOf(Cmd.Run.class, both.commands().getFirst()));
        assertEquals(DispatchResult.ignored(), second.handle(result));
        assertEquals(Cmd.none(), stack.update(result));
        assertEquals(List.of("late"), first.model().orElseThrow().tasks());
        assertTrue(second.model().orElseThrow().loading());
        stack.remove(first);
        assertEquals(List.of("late"), first.model().orElseThrow().tasks());
        assertThrows(IllegalStateException.class, () -> first.handle(result));
    }

    @SuppressWarnings("unchecked")
    private static Msg loaded(Cmd.Run<?> run) {
        return ((Cmd.Run<List<String>>) run).onSuccess().apply(List.of("late"));
    }
}

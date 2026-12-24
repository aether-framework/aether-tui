package de.splatgames.aether.tui.examples.docs.views;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.view.Keymap;
import de.splatgames.aether.tui.view.TeaView;
import de.splatgames.aether.tui.view.ViewContext;

import java.util.List;
import java.util.concurrent.Callable;

/** Loads tasks on r, with a model that never changes in place. */
// @start region="write-a-view-with-an-immutable-model-parts"
public final class ReloadView
        implements TeaView<ReloadView.Model, ReloadView.Event> {

    public record Model(List<String> tasks, boolean loading, String error) {
    }

    public sealed interface Event extends Msg {
        record Reload() implements Event { }
        record Loaded(List<String> tasks) implements Event { }
        record Failed(String reason) implements Event { }
        record Close() implements Event { }
    }

    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);

    private final Callable<List<String>> source;
    private final Keymap<Event> keys = new Keymap<>();

    public ReloadView(Callable<List<String>> source) {
        this.source = source;
        keys.bind(new KeyEvent.CharKey('r', Modifiers.NONE), "reload",
                new Event.Reload());
        keys.bind(new KeyEvent.CharKey('q', Modifiers.NONE), "close",
                new Event.Close());
    }
    // @end

    // @start region="write-a-view-with-an-immutable-model-update"
    @Override
    public Route<Event> route(Model model, Msg msg) {
        return switch (msg) {
            case Event event -> Route.update(event);
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    Route.handled(Cmd.quit());
            case Msg.Input(KeyEvent key) -> keys.actionFor(key)
                    .map(Route::update)
                    .orElseGet(Route::ignore);
            default -> Route.ignore();
        };
    }

    @Override
    public Next<Model> update(Model model, Event event) {
        return switch (event) {
            case Event.Reload() when model.loading() -> Next.of(model);
            case Event.Reload() -> Next.of(
                    new Model(model.tasks(), true, ""),
                    Cmd.run(source, Event.Loaded::new,
                            e -> new Event.Failed(String.valueOf(e.getMessage()))));
            case Event.Loaded(var tasks) ->
                    Next.of(new Model(List.copyOf(tasks), false, ""));
            case Event.Failed(String reason) ->
                    Next.of(new Model(model.tasks(), false, reason));
            case Event.Close() -> Next.closing(model);
        };
    }
    // @end

    // @start region="write-a-view-with-an-immutable-model-render"
    @Override
    public Next<Model> init(ViewContext context) {
        return update(new Model(List.of(), false, ""), new Event.Reload());
    }

    @Override
    public void render(Model model, ScreenBuffer screen) {
        Style style = AetherContext.current().theme().baseStyle();
        screen.fill(0, 0, screen.width(), screen.height(),
                new Cell(" ", style));
        String status = model.loading() ? "Loading" : model.error();
        screen.putString(0, 0, "Tasks  " + status, style);
        for (int row = 0; row < model.tasks().size(); row++) {
            screen.putString(0, row + 1, model.tasks().get(row), style);
        }
    }
    // @end
}

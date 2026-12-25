package de.splatgames.aether.tui.examples.docs.testing;

// @start region="test-a-view-the-view"
import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.widgets.ListWidget;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Callable;

/** Loads the titles of the tasks, and marks one as done with Space. */
public final class TaskView implements View {

    record Loaded(List<String> titles) implements Msg {
    }

    record Failed(String reason) implements Msg {
    }

    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);
    private static final KeyEvent SPACE =
            new KeyEvent.CharKey(' ', Modifiers.NONE);

    private final Callable<List<String>> source;
    private final Set<String> done = new HashSet<>();
    private final ListWidget<String> list = new ListWidget<>(
            title -> (done.contains(title) ? "[x] " : "[ ] ") + title);
    private final FocusRing focus = new FocusRing();
    private String status = "Loading";

    public TaskView(Callable<List<String>> source) {
        this.source = source;
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        Cmd load = Cmd.run(source, Loaded::new,
                failure -> new Failed("Cannot load the tasks: " + failure));
        return Cmd.batch(focus.add(list), load);
    }

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Loaded(List<String> titles) -> {
                list.setItems(titles);
                status = "Space: done";
                yield DispatchResult.consumed();
            }
            case Failed(String reason) -> {
                status = reason;
                yield DispatchResult.consumed();
            }
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(KeyEvent key) when key.equals(SPACE) -> {
                list.selectedItem().ifPresent(this::toggle);
                yield DispatchResult.consumed();
            }
            case Msg.Input(InputEvent event) -> focus.dispatch(event);
            default -> DispatchResult.ignored();
        };
    }

    private void toggle(String title) {
        if (!done.remove(title)) {
            done.add(title);
        }
    }

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        int width = screen.width();
        int height = screen.height();
        screen.fill(0, 0, width, height, new Cell(" ", theme.baseStyle()));
        int rows = Math.max(0, height - 1);
        list.render(screen, new Region(0, 0, width, rows), theme);
        screen.putString(0, height - 1, status, theme.baseStyle());
    }
}
// @end

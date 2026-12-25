package de.splatgames.aether.tui.examples.docs.parts;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.widgets.ListWidget;

import java.util.List;

/** A header, two panes or one, and a footer, computed from the size of the window. */
public final class PanesView implements View {

    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);
    private static final int TWO_PANES = 40;

    private final ListWidget<String> people = new ListWidget<>(person -> person);
    private final ListWidget<String> tasks = new ListWidget<>(task -> task);
    private final FocusRing focus = new FocusRing();

    public PanesView() {
        people.setItems(List.of("Ada", "Grace"));
        tasks.setItems(List.of("Buy milk", "Water the plants"));
    }

    // @start region="lay-out-a-screen-resize"
    @Override
    public Cmd onEnter(ViewContext context) {
        Cmd added = focus.contains(tasks) ? Cmd.none() : focus.add(tasks);
        return Cmd.batch(added, resized(context.columns()));
    }

    private Cmd resized(int columns) {
        if (columns < TWO_PANES) {
            return focus.remove(people);
        }
        return focus.contains(people) ? Cmd.none() : focus.add(people);
    }

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(ResizeEvent(int columns, _)) ->
                    DispatchResult.consumed(resized(columns));
            case Msg.Input(var event) -> focus.dispatch(event);
            default -> DispatchResult.ignored();
        };
    }
    // @end

    // @start region="lay-out-a-screen-render"
    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        int width = screen.width();
        int height = screen.height();
        screen.fill(0, 0, width, height, new Cell(" ", theme.baseStyle()));
        if (width < 20 || height < 4) {
            screen.putString(0, 0, "Window too small", theme.baseStyle());
            return;
        }
        screen.putString(0, 0, "Tasks", theme.baseStyle().withBold(true));
        screen.putString(0, height - 1, "Ctrl+C: quit", theme.baseStyle());

        Region body = new Region(0, 1, width, height - 2);
        int left = width >= TWO_PANES ? width / 3 : 0;
        people.render(screen,
                new Region(body.x(), body.y(), left, body.height()), theme);
        int start = left == 0 ? 0 : left + 1;
        tasks.render(screen, new Region(start, body.y(),
                width - start, body.height()), theme);
    }
    // @end
}

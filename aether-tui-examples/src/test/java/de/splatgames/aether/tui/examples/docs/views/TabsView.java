package de.splatgames.aether.tui.examples.docs.views;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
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
import de.splatgames.aether.tui.widgets.TabBar;

import java.util.List;

/** One tab for open tasks and one for done tasks, each with a list of its own. */
public final class TabsView implements View {

    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);

    // @start region="switch-between-screens-tabs"
    private final TabBar tabs = new TabBar();
    private final List<ListWidget<String>> lists =
            List.of(new ListWidget<>(task -> task), new ListWidget<>(task -> task));
    private final FocusRing focus = new FocusRing();
    private ListWidget<String> shown = lists.getFirst();

    public TabsView() {
        tabs.setTabs(List.of("Open", "Done"));
        tabs.onSelectionChange(this::show);
        lists.get(0).setItems(List.of("Buy milk", "Water the plants"));
        lists.get(1).setItems(List.of("Call Ada"));
    }

    private Cmd show(int tab) {
        Cmd removed = focus.remove(shown);
        shown = lists.get(tab);
        return Cmd.batch(removed, focus.add(shown));
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        return focus.isEmpty()
                ? Cmd.batch(focus.add(tabs), focus.add(shown))
                : Cmd.none();
    }
    // @end

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(var event) -> focus.dispatch(event);
            default -> DispatchResult.ignored();
        };
    }

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        int width = screen.width();
        int height = screen.height();
        screen.fill(0, 0, width, height, new Cell(" ", theme.baseStyle()));
        tabs.render(screen, new Region(0, 0, width, 1), theme);
        shown.render(screen, new Region(0, 1, width, Math.max(0, height - 1)), theme);
    }
}

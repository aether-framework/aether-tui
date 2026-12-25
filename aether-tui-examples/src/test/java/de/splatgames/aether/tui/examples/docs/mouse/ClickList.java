package de.splatgames.aether.tui.examples.docs.mouse;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.view.ViewStack;
import de.splatgames.aether.tui.widgets.ListWidget;

import java.io.IOException;
import java.util.List;
import java.util.function.Function;

/** A list that reacts to clicks and the wheel. */
public final class ClickList implements View {

    private static final KeyEvent CTRL_C = new KeyEvent.CharKey('c', Modifiers.CONTROL);

    private final ListWidget<String> list = new ListWidget<>(Function.identity());
    private final FocusRing focus = new FocusRing();
    private ViewContext context;

    public ClickList() {
        list.setItems(List.of("Buy milk", "Call Ada", "Water the plants"));
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        this.context = context;
        return focus.contains(list) ? Cmd.none() : focus.add(list);
    }

    // @start region="react-to-the-mouse-list"
    @Override
    public MouseMode mouseMode() {
        return MouseMode.BUTTONS;
    }

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(MouseEvent mouse) -> list.handleMouse(mouse);
            case Msg.Input(InputEvent event) -> handleKey(event);
            default -> DispatchResult.ignored();
        };
    }
    // @end

    private DispatchResult handleKey(InputEvent event) {
        if (event.equals(CTRL_C)) {
            context.close();
            return DispatchResult.consumed();
        }
        return focus.dispatch(event);
    }

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        int width = screen.width();
        int height = screen.height();
        screen.fill(0, 0, width, height, new Cell(" ", theme.baseStyle()));
        list.render(screen, new Region(0, 0, width, Math.max(0, height - 1)), theme);
        String selected = list.selectedIndex().isPresent()
                ? list.items().get(list.selectedIndex().getAsInt()) : "nothing";
        screen.putString(0, height - 1, "Selected: " + selected, theme.baseStyle());
    }

    public static void main(String[] args) throws IOException {
        ViewStack views = new ViewStack();
        views.push(new ClickList());
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(views);
        }
    }
}

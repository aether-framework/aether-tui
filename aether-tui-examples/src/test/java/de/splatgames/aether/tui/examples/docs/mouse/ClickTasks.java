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
import de.splatgames.aether.tui.view.HoverTracker;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.view.ViewStack;
import de.splatgames.aether.tui.widgets.ListWidget;
import de.splatgames.aether.tui.widgets.TextInput;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** A list that reacts to clicks and the wheel, and a button to delete the selected task. */
public final class ClickTasks implements View {

    private static final KeyEvent CTRL_C = new KeyEvent.CharKey('c', Modifiers.CONTROL);
    private static final KeyEvent DELETE =
            new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.DELETE, Modifiers.NONE);

    private final List<String> tasks =
            new ArrayList<>(List.of("Buy milk", "Call Ada", "Water the plants"));
    private final TextInput filter = new TextInput();
    private final ListWidget<String> list = new ListWidget<>(Function.identity());
    private final FocusRing focus = new FocusRing();
    private final HoverTracker hover = new HoverTracker();
    private final Button delete = new Button("[ Delete ]", this::deleteSelected);
    private ViewContext context;

    public ClickTasks() {
        list.setItems(tasks);
        hover.register(delete);
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        this.context = context;
        if (focus.contains(list)) {
            return Cmd.none();
        }
        return Cmd.batch(focus.add(filter), focus.add(list));
    }

    private Cmd deleteSelected() {
        list.selectedIndex().ifPresent(tasks::remove);
        list.setItems(tasks);
        return Cmd.none();
    }

    // @start region="react-to-the-mouse-view"
    @Override
    public MouseMode mouseMode() {
        return MouseMode.ALL_MOTION;
    }

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(MouseEvent mouse) -> handleMouse(mouse);
            case Msg.Input(InputEvent event) -> handleKey(event);
            default -> DispatchResult.ignored();
        };
    }

    private DispatchResult handleMouse(MouseEvent mouse) {
        if (hover.handle(mouse) instanceof DispatchResult.Consumed onButton) {
            return onButton;
        }
        DispatchResult onList = list.handleMouse(mouse);
        if (onList instanceof DispatchResult.Consumed(Cmd effect)
                && mouse.action() == MouseEvent.Action.PRESS) {
            return DispatchResult.consumed(
                    Cmd.batch(effect, focus.focus(list)));
        }
        return onList;
    }
    // @end

    private DispatchResult handleKey(InputEvent event) {
        if (event.equals(CTRL_C)) {
            context.close();
            return DispatchResult.consumed();
        }
        if (event.equals(DELETE) && list.isFocused()) {
            return DispatchResult.consumed(deleteSelected());
        }
        return focus.dispatch(event);
    }

    // @start region="react-to-the-mouse-suspend"
    @Override
    public Cmd onSuspend() {
        return hover.clear();
    }
    // @end

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        int width = screen.width();
        int height = screen.height();
        screen.fill(0, 0, width, height, new Cell(" ", theme.baseStyle()));
        filter.render(screen, new Region(0, 0, width, 1), theme);
        list.render(screen, new Region(0, 1, width, Math.max(0, height - 2)), theme);
        delete.render(screen, 0, Math.max(0, height - 1), theme);
    }

    boolean isListFocused() {
        return list.isFocused();
    }

    public static void main(String[] args) throws IOException {
        ViewStack views = new ViewStack();
        views.push(new ClickTasks());
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(views);
        }
    }
}

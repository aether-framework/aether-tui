package de.splatgames.aether.tui.examples.docs.typing;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.view.ViewStack;
import de.splatgames.aether.tui.widgets.TextInput;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** A view with one text field that adds tasks. */
public final class AddTask implements View {

    private final List<String> tasks = new ArrayList<>();
    private ViewContext context;

    // @start region="let-the-user-type-text-field"
    private final TextInput title = new TextInput();
    private final FocusRing focus = new FocusRing();
    private String problem = "";

    public AddTask() {
        title.setPlaceholder("What is there to do?");
        title.onSubmit(this::add);
        title.onChange(text -> {
            problem = "";
            return Cmd.none();
        });
    }

    private Cmd add(String text) {
        String task = text.strip();
        if (task.isEmpty()) {
            problem = "Type a title first";
        } else if (tasks.contains(task)) {
            problem = "This task exists already";
        } else {
            tasks.add(task);
            title.setText("");
        }
        return Cmd.none();
    }
    // @end

    // @start region="let-the-user-type-text-view"
    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);

    @Override
    public Cmd onEnter(ViewContext context) {
        this.context = context;
        return focus.contains(title) ? Cmd.none() : focus.add(title);
    }

    @Override
    public DispatchResult handle(Msg msg) {
        if (msg instanceof Msg.Input(InputEvent event)) {
            if (event.equals(CTRL_C)) {
                context.close();
                return DispatchResult.consumed();
            }
            return focus.dispatch(event);
        }
        return DispatchResult.ignored();
    }
    // @end

    // @start region="let-the-user-type-text-render"
    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        Style style = theme.baseStyle();
        int width = screen.width();
        screen.fill(0, 0, width, screen.height(), new Cell(" ", style));
        int start = screen.putString(0, 0, "New task: ", style);
        title.render(screen,
                new Region(start, 0, Math.max(0, width - start), 1), theme);
        screen.putString(start, 1, problem, style.withForeground(theme.error()));
        for (int row = 0; row < tasks.size(); row++) {
            screen.putString(0, row + 2, "- " + tasks.get(row), style);
        }
    }
    // @end

    public static void main(String[] args) throws IOException {
        ViewStack views = new ViewStack();
        views.push(new AddTask());
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(views);
        }
    }
}

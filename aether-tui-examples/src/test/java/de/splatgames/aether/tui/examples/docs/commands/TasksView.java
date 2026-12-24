package de.splatgames.aether.tui.examples.docs.commands;

// @start region="run-typed-commands-view"
import de.splatgames.aether.tui.command.CommandException;
import de.splatgames.aether.tui.command.CommandRegistry;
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
import de.splatgames.aether.tui.widgets.TextInput;

import java.util.ArrayList;
import java.util.List;

final class TasksView implements View {

    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);

    private final TaskStore tasks;
    private final CommandRegistry registry;
    private final List<String> lines = new ArrayList<>();
    private final TextInput input = new TextInput();
    private final FocusRing focus = new FocusRing();
    private ViewContext context;

    TasksView(TaskStore tasks) {
        this.tasks = tasks;
        this.registry = new TaskCommands(tasks, this::show).registry();
        input.setPlaceholder("A new task, or /list, /done 1, /quit");
        input.onSubmit(this::submit);
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        this.context = context;
        return focus.add(input);
    }

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(InputEvent event) -> focus.dispatch(event);
            case TaskCommands.Imported(List<String> titles) -> {
                titles.forEach(tasks::add);
                show(titles.size() + " tasks added");
                yield DispatchResult.consumed();
            }
            case TaskCommands.NotImported(String reason) -> {
                show("error: " + reason);
                yield DispatchResult.consumed();
            }
            default -> DispatchResult.ignored();
        };
    }

    // The next two methods run on the thread of the event loop.
    private Cmd submit(String text) {
        if (text.isBlank()) {
            return Cmd.none();
        }
        if (!text.startsWith("/")) {
            input.setText("");
            tasks.add(text);
            show("added: " + text);
            return Cmd.none();
        }
        try {
            Cmd effect = registry.execute(text.substring(1), context.stack());
            input.setText("");
            return effect;
        } catch (CommandException e) {
            show("error: " + e.getMessage());
            return Cmd.none();
        }
    }

    private void show(String line) {
        lines.add(line);
        if (lines.size() > 500) {
            lines.removeFirst();
        }
    }

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        screen.fill(0, 0, screen.width(), screen.height(),
                new Cell(" ", theme.baseStyle()));
        int rows = Math.max(0, screen.height() - 1);
        int first = Math.max(0, lines.size() - rows);
        for (int row = 0; row < Math.min(rows, lines.size()); row++) {
            screen.putString(0, row, lines.get(first + row), theme.baseStyle());
        }
        if (screen.height() > 0) {
            input.render(screen, new Region(0, rows, screen.width(), 1), theme);
        }
    }
}
// @end

package de.splatgames.aether.tui.examples.docs.tutorial.part5;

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
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.widgets.ListWidget;
import de.splatgames.aether.tui.widgets.Spinner;
import de.splatgames.aether.tui.widgets.TextInput;

import java.util.List;
import java.util.concurrent.Callable;

public final class TaskView implements View {

    static final KeyEvent CTRL_C = new KeyEvent.CharKey('c', Modifiers.CONTROL);
    private static final KeyEvent Q = new KeyEvent.CharKey('q', Modifiers.NONE);
    private static final KeyEvent SPACE = new KeyEvent.CharKey(' ', Modifiers.NONE);
    private static final KeyEvent D = new KeyEvent.CharKey('d', Modifiers.NONE);

    private final TaskList tasks;
    private final Callable<List<Task>> loader;
    private final ListWidget<Task> list = new ListWidget<>(Task::line);
    private final TextInput input = new TextInput();
    private final FocusRing focus = new FocusRing();
    private final Spinner spinner = new Spinner();
    private final CommandRegistry commands;
    private String notLoaded = "Still loading. Press Enter again later.";
    private String status = "";
    private ViewContext context;

    // @start region="tutorial-5-constructor"
    public TaskView(TaskList tasks, Callable<List<Task>> loader) {
        this.tasks = tasks;
        this.loader = loader;
        commands = TaskCommands.create(tasks, answer -> status = answer);
        input.setPlaceholder("New task or /command");
        input.onSubmit(this::submit);
    }
    // @end

    record Loaded(List<Task> tasks) implements Msg {
    }

    record Failed(String reason) implements Msg {
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        this.context = context;
        Cmd load = Cmd.run(loader, Loaded::new,
                failure -> new Failed(failure.toString()));
        return Cmd.batch(
                focus.add(list), focus.add(input), spinner.start(), load);
    }

    @Override
    public DispatchResult handle(Msg msg) {
        if (msg instanceof Msg.Input) {
            status = "";
        }
        return switch (msg) {
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(KeyEvent key)
                    when list.isFocused() && key.equals(Q) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(KeyEvent key)
                    when list.isFocused() && key.equals(SPACE) -> {
                toggle();
                yield DispatchResult.consumed();
            }
            case Msg.Input(KeyEvent key)
                    when list.isFocused() && key.equals(D) -> {
                askToDelete();
                yield DispatchResult.consumed();
            }
            case Msg.Input(InputEvent event) -> focus.dispatch(event);
            case Loaded(List<Task> read) -> {
                spinner.stop();
                status = "";
                tasks.load(read);
                list.setItems(tasks.all());
                yield DispatchResult.consumed();
            }
            case Failed(String reason) -> {
                spinner.stop();
                notLoaded = "Cannot read the tasks: " + reason;
                status = notLoaded;
                yield DispatchResult.consumed();
            }
            default -> spinner.handle(msg);
        };
    }

    private void toggle() {
        list.selectedIndex().ifPresent(tasks::toggle);
        list.setItems(tasks.all());
    }

    private void askToDelete() {
        list.selectedItem().ifPresent(task -> {
            String question = "Delete \"" + task.title() + "\"?";
            context.stack().push(new ConfirmDialog(question, () -> {
                tasks.remove(task);
                list.setItems(tasks.all());
            }));
        });
    }

    // @start region="tutorial-5-submit"
    private Cmd submit(String text) {
        if (!tasks.isLoaded()) {
            status = notLoaded;
            return Cmd.none();
        }
        if (text.startsWith("/")) {
            return runCommand(text.substring(1));
        }
        if (!text.isBlank()) {
            tasks.add(text);
            list.setItems(tasks.all());
            list.select(tasks.all().size() - 1);
        }
        input.setText("");
        return Cmd.none();
    }

    private Cmd runCommand(String line) {
        try {
            Cmd effect = commands.execute(line, context.stack());
            list.setItems(tasks.all());
            input.setText("");
            return effect;
        } catch (CommandException e) {
            status = "Error: " + e.getMessage();
            return Cmd.none();
        }
    }
    // @end

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        Style style = theme.baseStyle();
        int width = screen.width();
        int height = screen.height();
        screen.fill(0, 0, width, height, new Cell(" ", style));
        screen.putString(0, 0, "Tasks", style.withBold(true));
        Region middle = new Region(0, 1, width, Math.max(0, height - 3));
        if (spinner.isRunning()) {
            spinner.render(screen, middle, theme);
            screen.putString(2, 1, "Loading", style);
        } else {
            list.render(screen, middle, theme);
        }
        if (height > 2) {
            screen.putString(0, height - 2, "+", style);
            input.render(screen,
                    new Region(2, height - 2, Math.max(0, width - 2), 1), theme);
        }
        screen.putString(0, height - 1,
                status.isEmpty() ? hint() : status, style.withDim(true));
    }

    private String hint() {
        return list.isFocused()
                ? "Space: done  d: delete  Tab: new task  q: quit"
                : "Enter: add  Tab: list  Ctrl+C: quit";
    }
}

package de.splatgames.aether.tui.examples.docs.tutorial.part3;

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
import de.splatgames.aether.tui.widgets.TextInput;

public final class TaskView implements View {

    static final KeyEvent CTRL_C = new KeyEvent.CharKey('c', Modifiers.CONTROL);
    private static final KeyEvent Q = new KeyEvent.CharKey('q', Modifiers.NONE);
    private static final KeyEvent SPACE = new KeyEvent.CharKey(' ', Modifiers.NONE);
    private static final KeyEvent D = new KeyEvent.CharKey('d', Modifiers.NONE);

    private final TaskList tasks;
    private final ListWidget<Task> list = new ListWidget<>(Task::line);
    private final TextInput input = new TextInput();
    private final FocusRing focus = new FocusRing();
    private ViewContext context;

    public TaskView(TaskList tasks) {
        this.tasks = tasks;
        list.setItems(tasks.all());
        input.setPlaceholder("New task");
        input.onSubmit(this::submit);
    }

    // @start region="tutorial-3-enter"
    @Override
    public Cmd onEnter(ViewContext context) {
        this.context = context;
        return Cmd.batch(focus.add(list), focus.add(input));
    }
    // @end

    // @start region="tutorial-3-handle"
    @Override
    public DispatchResult handle(Msg msg) {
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
            default -> DispatchResult.ignored();
        };
    }
    // @end

    private void toggle() {
        list.selectedIndex().ifPresent(tasks::toggle);
        list.setItems(tasks.all());
    }

    // @start region="tutorial-3-ask"
    private void askToDelete() {
        list.selectedItem().ifPresent(task -> {
            String question = "Delete \"" + task.title() + "\"?";
            context.stack().push(new ConfirmDialog(question, () -> {
                tasks.remove(task);
                list.setItems(tasks.all());
            }));
        });
    }
    // @end

    private Cmd submit(String text) {
        if (!text.isBlank()) {
            tasks.add(text.strip());
            list.setItems(tasks.all());
            list.select(tasks.all().size() - 1);
        }
        input.setText("");
        return Cmd.none();
    }

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        Style style = theme.baseStyle();
        int width = screen.width();
        int height = screen.height();
        screen.fill(0, 0, width, height, new Cell(" ", style));
        screen.putString(0, 0, "Tasks", style.withBold(true));
        list.render(screen, new Region(0, 1, width, Math.max(0, height - 3)), theme);
        if (height > 2) {
            screen.putString(0, height - 2, "+", style);
            input.render(screen,
                    new Region(2, height - 2, Math.max(0, width - 2), 1), theme);
        }
        screen.putString(0, height - 1, hint(), style.withDim(true));
    }

    private String hint() {
        return list.isFocused()
                ? "Space: done  d: delete  Tab: new task  q: quit"
                : "Enter: add  Tab: list  Ctrl+C: quit";
    }
}

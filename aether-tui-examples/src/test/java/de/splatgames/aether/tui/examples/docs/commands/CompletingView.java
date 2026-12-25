package de.splatgames.aether.tui.examples.docs.commands;

import de.splatgames.aether.tui.command.CommandException;
import de.splatgames.aether.tui.command.CommandRegistry;
import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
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

/** A command field with completion in the last row, and what Tab found in the row over it. */
final class CompletingView implements View {

    private static final KeyEvent CTRL_C = new KeyEvent.CharKey('c', Modifiers.CONTROL);

    private final TaskStore tasks;
    private final CommandRegistry registry;
    private final TextInput input = new TextInput();
    private final FocusRing focus = new FocusRing();
    private final CommandCompletion completion;
    private String answer = "";
    private ViewContext context;

    CompletingView(TaskStore tasks) {
        this.tasks = tasks;
        registry = new TaskCommands(tasks, this::show).registry();
        completion = new CommandCompletion(registry, input);
        input.onSubmit(this::submit);
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        this.context = context;
        return focus.add(input);
    }

    // @start region="complete-commands-tab"
    private static final KeyEvent TAB =
            new KeyEvent.SpecialKey(SpecialKeyType.TAB, Modifiers.NONE);

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(KeyEvent key)
                    when key.equals(TAB) && input.text().startsWith("/") -> {
                completion.complete();
                yield DispatchResult.consumed();
            }
            case Msg.Input(InputEvent event) -> {
                completion.clear();
                yield focus.dispatch(event);
            }
            default -> DispatchResult.ignored();
        };
    }
    // @end

    // @start region="run-typed-commands-submit"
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
    // @end

    private void show(String line) {
        answer = line;
    }

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", theme.baseStyle()));
        int last = screen.height() - 1;
        if (last >= 2) {
            screen.putString(0, 0, answer, theme.baseStyle());
        }
        if (last >= 1) {
            screen.putString(0, last - 1, completion.hint(), theme.baseStyle().withDim(true));
        }
        if (last >= 0) {
            input.render(screen, new Region(0, last, screen.width(), 1), theme);
        }
    }
}

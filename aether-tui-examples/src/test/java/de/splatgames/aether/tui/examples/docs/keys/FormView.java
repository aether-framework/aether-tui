package de.splatgames.aether.tui.examples.docs.keys;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.FunctionKey;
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

/** Two text fields, and a third one that F2 shows and hides. */
// @start region="move-the-focus-between-fields-view"
public final class FormView implements View {

    private static final KeyEvent F2 = new FunctionKey(2, Modifiers.NONE);
    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);

    private final TextInput title = new TextInput();
    private final TextInput person = new TextInput();
    private final TextInput note = new TextInput();
    private final FocusRing focus = new FocusRing();

    @Override
    public Cmd onEnter(ViewContext context) {
        if (!focus.isEmpty()) {
            return Cmd.none();
        }
        return Cmd.batch(focus.add(title), focus.add(person));
    }

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(KeyEvent key) when key.equals(F2) ->
                    DispatchResult.consumed(toggleNote());
            case Msg.Input(var event) -> focus.dispatch(event);
            default -> DispatchResult.ignored();
        };
    }
    // @end

    // @start region="move-the-focus-between-fields-hide"
    private Cmd toggleNote() {
        if (focus.contains(note)) {
            return focus.remove(note);
        }
        return Cmd.batch(focus.add(note), focus.focus(note));
    }

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        screen.fill(0, 0, screen.width(), screen.height(),
                new Cell(" ", theme.baseStyle()));
        row(screen, 0, "Title", title, theme);
        row(screen, 1, "Person", person, theme);
        if (focus.contains(note)) {
            row(screen, 2, "Note", note, theme);
        }
        screen.putString(0, 3, "Tab: next field  F2: note", theme.baseStyle());
    }

    private static void row(ScreenBuffer screen, int y, String label,
                            TextInput field, Theme theme) {
        String mark = field.isFocused() ? "> " : "  ";
        screen.putString(0, y, mark + label, theme.baseStyle());
        int width = Math.max(0, screen.width() - 9);
        field.render(screen, new Region(9, y, width, 1), theme);
    }
    // @end
}

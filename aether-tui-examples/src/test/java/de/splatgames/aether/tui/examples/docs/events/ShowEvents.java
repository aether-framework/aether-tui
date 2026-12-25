package de.splatgames.aether.tui.examples.docs.events;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.input.PasteEvent;
import de.splatgames.aether.tui.input.ResizeEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.terminal.Terminal;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Shows every input event that reaches a program, the latest one first. */
// @start region="which-keys-arrive-show-events"
public final class ShowEvents implements Program {

    private static final int KEPT = 100;

    private final List<String> lines = new ArrayList<>();

    @Override
    public Cmd init() {
        return Cmd.mouseMode(MouseMode.BUTTONS);
    }

    @Override
    public Cmd update(Msg msg) {
        if (msg instanceof Msg.Input(InputEvent event)) {
            if (event instanceof KeyEvent.CharKey(int key, Modifiers modifiers)
                    && key == 'c' && modifiers.control()) {
                return Cmd.quit();
            }
            lines.addFirst(describe(event));
            if (lines.size() > KEPT) {
                lines.removeLast();
            }
        }
        return Cmd.none();
    }

    private static String describe(InputEvent event) {
        return switch (event) {
            case KeyEvent.CharKey(int key, Modifiers modifiers) ->
                    String.format(Locale.ROOT, "CharKey %s U+%04X ",
                            Character.toString(key), key) + names(modifiers);
            case KeyEvent.SpecialKey(SpecialKeyType key, Modifiers modifiers) ->
                    "SpecialKey " + key + " " + names(modifiers);
            case KeyEvent.FunctionKey(int number, Modifiers modifiers) ->
                    "FunctionKey " + number + " " + names(modifiers);
            case MouseEvent mouse ->
                    "MouseEvent " + mouse.action() + " " + mouse.button()
                            + " x=" + mouse.x() + " y=" + mouse.y() + " "
                            + names(mouse.modifiers());
            case PasteEvent(String text) ->
                    "PasteEvent " + text.length() + " chars";
            case ResizeEvent resize ->
                    "ResizeEvent " + resize.columns() + " x " + resize.rows();
        };
    }

    private static String names(Modifiers modifiers) {
        return (modifiers.control() ? "CONTROL " : "")
                + (modifiers.alt() ? "ALT " : "")
                + (modifiers.shift() ? "SHIFT " : "")
                + (modifiers.meta() ? "META" : "");
    }

    @Override
    public void render(ScreenBuffer screen) {
        Style style = AetherContext.current().theme().baseStyle();
        Cell blank = new Cell(" ", style);
        screen.fill(0, 0, screen.width(), screen.height(), blank);
        screen.putString(0, 0, "Press any key. Ctrl+C: quit", style);
        for (int row = 0; row < lines.size(); row++) {
            screen.putString(0, row + 1, lines.get(row), style);
        }
    }

    public static void main(String[] args) throws IOException {
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(new ShowEvents());
        }
    }
}
// @end

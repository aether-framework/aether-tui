package de.splatgames.aether.tui.examples.docs.colors;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.Terminal;

import java.io.IOException;
import java.util.List;

/** Shows the state of tasks in color and in words. */
final class TaskStates implements Program {

    @Override
    public Cmd update(Msg msg) {
        if (msg instanceof Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                && (key == 'q' || (key == 'c' && modifiers.control()))) {
            return Cmd.quit();
        }
        return Cmd.none();
    }

    // @start region="choose-colors-and-a-theme-render"
    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        Style style = theme.baseStyle();
        Style late = style.withForeground(theme.error()).withBold(true);
        Style done = style.withForeground(theme.success());
        screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", style));
        int next = screen.putString(0, 0, "[late] ", late);
        screen.putString(next, 0, "Buy milk", style);
        next = screen.putString(0, 1, "[done] ", done);
        screen.putString(next, 1, "Call Ada", style.withDim(true));
        screen.putString(0, 2, "q: quit", style);
    }
    // @end

    public static void main(String[] args) throws IOException {
        try (Terminal terminal = Terminal.open()) {
            Themes.run(terminal, new TaskStates(), List.of(args).contains("--light"));
        }
    }
}

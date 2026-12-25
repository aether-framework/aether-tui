package de.splatgames.aether.tui.examples.docs.drawing;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Position;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.Terminal;

import java.io.IOException;
import java.util.List;

/** Draws a box with tasks, a colored text, and a line at the bottom. */
public final class DrawTasks implements Program {

    private final List<String> tasks =
            List.of("Buy milk", "Call Ada about the garden");

    @Override
    public Cmd update(Msg msg) {
        if (msg instanceof Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                && (key == 'q' || (key == 'c' && modifiers.control()))) {
            return Cmd.quit();
        }
        return Cmd.none();
    }

    // @start region="draw-on-the-screen-render"
    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        Style style = theme.baseStyle();
        int width = screen.width();
        int height = screen.height();
        screen.fill(0, 0, width, height, new Cell(" ", style));

        int next = screen.putString(0, 0, "Tasks ", style.withBold(true));
        screen.putString(next, 0, tasks.size() + " open",
                style.withForeground(theme.accent()));

        Box.draw(screen, 0, 1, 20, tasks.size() + 2, style);
        ScreenBuffer inside = new ScreenBuffer(18, tasks.size());
        inside.fill(0, 0, 18, tasks.size(), new Cell(" ", style));
        for (int row = 0; row < tasks.size(); row++) {
            inside.putString(0, row, tasks.get(row), style);
        }
        screen.draw(1, 2, inside.toFrame());

        screen.putString(0, height - 1, "q: quit", style.withDim(true));
    }
    // @end

    // @start region="draw-on-the-screen-cursor"
    static void drawPrompt(ScreenBuffer screen, int row,
            String typed, Style style) {
        int end = screen.putString(0, row, "> " + typed, style);
        if (end < screen.width() && row >= 0 && row < screen.height()) {
            screen.setCursor(new Position(end, row));
        }
    }
    // @end

    public static void main(String[] args) throws IOException {
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(new DrawTasks());
        }
    }
}

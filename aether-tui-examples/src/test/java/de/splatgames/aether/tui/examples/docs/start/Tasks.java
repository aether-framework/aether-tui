package de.splatgames.aether.tui.examples.docs.start;

// @start region="run-your-first-program-tasks"
import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.terminal.Terminal;

import java.io.IOException;
import java.util.List;

public final class Tasks implements Program {

    private final List<String> titles =
            List.of("Buy milk", "Call Ada", "Water the plants");
    private final boolean[] done = new boolean[titles.size()];
    private int selected;

    @Override
    public Cmd update(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent.SpecialKey(SpecialKeyType key, _)) -> {
                move(key);
                yield Cmd.none();
            }
            case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers)) -> {
                if (key == 'q' || (key == 'c' && modifiers.control())) {
                    yield Cmd.quit();
                }
                if (key == ' ') {
                    done[selected] = !done[selected];
                }
                yield Cmd.none();
            }
            default -> Cmd.none();
        };
    }

    private void move(SpecialKeyType key) {
        if (key == SpecialKeyType.UP && selected > 0) {
            selected--;
        } else if (key == SpecialKeyType.DOWN && selected < titles.size() - 1) {
            selected++;
        }
    }

    @Override
    public void render(ScreenBuffer screen) {
        Style style = AetherContext.current().theme().baseStyle();
        screen.putString(0, 0, "Tasks", style.withBold(true));
        for (int row = 0; row < titles.size(); row++) {
            String cursor = row == selected ? "> " : "  ";
            String box = done[row] ? "[x] " : "[ ] ";
            screen.putString(0, row + 1, cursor + box + titles.get(row), style);
        }
        screen.putString(0, 5, "Space: done  q: quit", style);
    }

    public static void main(String[] args) throws IOException {
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(new Tasks());
        }
    }
}
// @end

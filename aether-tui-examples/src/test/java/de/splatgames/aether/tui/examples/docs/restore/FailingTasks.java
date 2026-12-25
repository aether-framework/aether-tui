package de.splatgames.aether.tui.examples.docs.restore;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.terminal.Terminal;

import java.io.IOException;
import java.util.List;

public final class FailingTasks implements Program {

    private final List<String> titles = List.of("Buy milk");

    @Override
    public Cmd update(Msg msg) {
        if (msg instanceof Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))) {
            if (key == 'f') {
                throw new IllegalStateException("task 7 has no title");
            }
            if (key == 'q' || (key == 'c' && modifiers.control())) {
                return Cmd.quit();
            }
        }
        return Cmd.none();
    }

    @Override
    public void render(ScreenBuffer screen) {
        screen.putString(0, 0, "[ ] " + titles.getFirst(), Style.DEFAULT);
        screen.putString(0, 1, "f: fail  q: quit", Style.DEFAULT);
    }

    // @start region="how-the-terminal-is-restored-main"
    public static void main(String[] args) {
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(new FailingTasks());
        } catch (IOException | RuntimeException e) {
            e.printStackTrace();
            System.exit(1);
        }
    }
    // @end
}

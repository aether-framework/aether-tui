package de.splatgames.aether.tui.examples.docs.background;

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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;

public final class LoadTasks implements Program {

    // @start region="load-data-in-the-background-messages"
    record Loaded(List<String> titles) implements Msg { }

    record LoadFailed(Exception cause) implements Msg { }

    private final Callable<List<String>> source;
    private List<String> titles = List.of();
    private String status = "Loading, please wait";

    LoadTasks(Callable<List<String>> source) {
        this.source = source;
    }
    // @end

    // @start region="load-data-in-the-background-program"
    @Override
    public Cmd init() {
        return Cmd.run(source, Loaded::new, LoadFailed::new);
    }

    @Override
    public Cmd update(Msg msg) {
        return switch (msg) {
            case Loaded(List<String> loaded) -> {
                titles = loaded;
                status = loaded.size() + " tasks";
                yield Cmd.none();
            }
            case LoadFailed(Exception cause) -> {
                status = "Cannot load: " + cause;
                yield Cmd.none();
            }
            case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                    when key == 'q' || (key == 'c' && modifiers.control()) ->
                    Cmd.quit();
            default -> Cmd.none();
        };
    }
    // @end

    @Override
    public void render(ScreenBuffer screen) {
        screen.putString(0, 0, status, Style.DEFAULT.withBold(true));
        for (int row = 0; row < titles.size(); row++) {
            screen.putString(0, row + 1, "[ ] " + titles.get(row), Style.DEFAULT);
        }
    }

    // @start region="load-data-in-the-background-main"
    public static void main(String[] args) throws IOException {
        Path file = Path.of("tasks.txt");
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(new LoadTasks(() -> Files.readAllLines(file)));
        }
    }
    // @end
}

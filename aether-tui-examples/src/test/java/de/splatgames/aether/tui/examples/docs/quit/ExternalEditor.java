package de.splatgames.aether.tui.examples.docs.quit;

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

public final class ExternalEditor implements Program {

    private final List<String> titles;
    private boolean edit;

    ExternalEditor(List<String> titles) {
        this.titles = titles;
    }

    boolean edit() {
        return edit;
    }

    @Override
    public Cmd update(Msg msg) {
        if (msg instanceof Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                && (key == 'e' || key == 'q' || (key == 'c' && modifiers.control()))) {
            edit = key == 'e';
            return Cmd.quit();
        }
        return Cmd.none();
    }

    @Override
    public void render(ScreenBuffer screen) {
        for (int row = 0; row < titles.size(); row++) {
            screen.putString(0, row, "[ ] " + titles.get(row), Style.DEFAULT);
        }
        screen.putString(0, screen.height() - 1, "e: edit  q: quit", Style.DEFAULT);
    }

    // @start region="quit-a-program-editor"
    static void run(Terminal terminal, Path file, List<String> editor)
            throws IOException, InterruptedException {
        boolean again = true;
        while (again) {
            ExternalEditor program = new ExternalEditor(Files.readAllLines(file));
            try (EventLoop loop = EventLoop.builder(terminal).build()) {
                loop.run(program);
            }
            again = program.edit();
            if (again) {
                new ProcessBuilder(editor).inheritIO().start().waitFor();
            }
        }
    }
    // @end

    public static void main(String[] args) throws IOException, InterruptedException {
        Path file = Path.of("tasks.txt");
        try (Terminal terminal = Terminal.open()) {
            run(terminal, file, List.of("vi", file.toString()));
        }
    }
}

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
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;

public final class EditTasks implements Program {

    private final List<String> titles;
    private boolean changed;
    private boolean asking;
    private boolean save;

    EditTasks(List<String> titles) {
        this.titles = new ArrayList<>(titles);
    }

    List<String> titles() {
        return titles;
    }

    boolean save() {
        return save;
    }

    // @start region="quit-a-program-keys"
    @Override
    public Cmd update(Msg msg) {
        if (!(msg instanceof Msg.Input(
                KeyEvent.CharKey(int key, Modifiers modifiers)))) {
            return Cmd.none();
        }
        boolean controlC = key == 'c' && modifiers.control();
        if (asking) {
            return answer(key, controlC);
        }
        if (key == 'q' || controlC) {
            asking = changed;
            return changed ? Cmd.none() : Cmd.quit();
        }
        if (key == 'a') {
            titles.add("New task");
            changed = true;
        }
        return Cmd.none();
    }

    private Cmd answer(int key, boolean controlC) {
        if (key == 'y' || key == 'n' || controlC) {
            save = key == 'y';
            return Cmd.quit();
        }
        asking = false;
        return Cmd.none();
    }
    // @end

    @Override
    public void render(ScreenBuffer screen) {
        for (int row = 0; row < titles.size(); row++) {
            screen.putString(0, row, "[ ] " + titles.get(row), Style.DEFAULT);
        }
        String line = asking ? "Save the changes? y / n, other keys: go on" : "a: add  q: quit";
        screen.putString(0, screen.height() - 1, line, Style.DEFAULT);
    }

    // @start region="quit-a-program-main"
    public static void main(String[] args) {
        Path file = Path.of("tasks.txt");
        try {
            EditTasks program = new EditTasks(Files.readAllLines(file));
            try (Terminal terminal = Terminal.open();
                    EventLoop loop = EventLoop.builder(terminal).build()) {
                loop.run(program);
            }
            if (program.save()) {
                write(file, program.titles());
                System.out.println("Saved " + program.titles().size() + " tasks.");
            }
        } catch (IOException e) {
            System.err.println("tasks: " + e);
            System.exit(1);
        }
    }

    static void write(Path file, List<String> titles) throws IOException {
        Path next = file.resolveSibling(file.getFileName() + ".new");
        Files.write(next, titles);
        Files.move(next, file, StandardCopyOption.ATOMIC_MOVE);
    }
    // @end

    // @start region="quit-a-program-permissions"
    static void writePrivate(Path link, List<String> titles)
            throws IOException {
        Path file = link.toRealPath();
        Path next = file.resolveSibling(file.getFileName() + ".new");
        Files.deleteIfExists(next);
        Files.createFile(next, PosixFilePermissions.asFileAttribute(
                Files.getPosixFilePermissions(file)));
        Files.write(next, titles);
        Files.move(next, file, StandardCopyOption.ATOMIC_MOVE);
    }
    // @end
}

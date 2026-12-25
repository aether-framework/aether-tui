package de.splatgames.aether.tui.examples.docs.post;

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
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class ImportTasks implements Program {

    record Imported(List<String> titles) implements Msg { }

    record ImportFailed(Exception cause) implements Msg { }

    private final List<Path> files;
    private String status = "i: import  q: quit";

    // @start region="send-messages-from-another-thread-import"
    private final EventLoop loop;
    private final ImportProgress progress = new ImportProgress();

    ImportTasks(EventLoop loop, List<Path> files) {
        this.loop = loop;
        this.files = List.copyOf(files);
    }

    private Cmd startImport() {
        return Cmd.run(this::readAll, Imported::new, ImportFailed::new);
    }

    private List<String> readAll() throws IOException {
        List<String> titles = new ArrayList<>();
        for (int done = 0; done < files.size(); done++) {
            titles.addAll(Files.readAllLines(files.get(done)));
            progress.report(loop, done + 1, files.size());
        }
        return titles;
    }

    private void showProgress() {
        ImportProgress.Progress latest = progress.take();
        status = latest.done() + " of " + latest.total() + " files";
    }
    // @end

    @Override
    public Cmd update(Msg msg) {
        return switch (msg) {
            case ImportProgress.Changed() -> {
                showProgress();
                yield Cmd.none();
            }
            case Imported(List<String> titles) -> {
                status = "Imported " + titles.size() + " tasks";
                yield Cmd.none();
            }
            case ImportFailed(Exception cause) -> {
                status = "Problem: " + cause;
                yield Cmd.none();
            }
            case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers)) -> {
                if (key == 'i') {
                    yield startImport();
                }
                yield key == 'q' || (key == 'c' && modifiers.control()) ? Cmd.quit() : Cmd.none();
            }
            default -> Cmd.none();
        };
    }

    @Override
    public void render(ScreenBuffer screen) {
        screen.putString(0, 0, status, Style.DEFAULT);
    }

    public static void main(String[] args) throws IOException {
        List<Path> files = Arrays.stream(args).map(Path::of).toList();
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(new ImportTasks(loop, files));
        }
    }
}

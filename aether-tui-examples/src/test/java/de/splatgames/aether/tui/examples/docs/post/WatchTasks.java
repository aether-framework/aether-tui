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
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.util.List;

public final class WatchTasks implements Program {

    record Loaded(int request, List<String> titles) implements Msg { }

    record LoadFailed(int request, Exception cause) implements Msg { }

    // @start region="send-messages-from-another-thread-message"
    record FileChanged() implements Msg { }

    record WatchFailed(Exception cause) implements Msg { }
    // @end

    private final Path file;
    private List<String> titles = List.of();
    private String status = "Loading";
    private String watchProblem = "";
    private int lastRequest;

    WatchTasks(Path file) {
        this.file = file;
    }

    @Override
    public Cmd init() {
        return load();
    }

    // @start region="send-messages-from-another-thread-load"
    private Cmd load() {
        int request = ++lastRequest;
        return Cmd.run(() -> Files.readAllLines(file),
                loaded -> new Loaded(request, loaded),
                cause -> new LoadFailed(request, cause));
    }
    // @end

    @Override
    public Cmd update(Msg msg) {
        return switch (msg) {
            case FileChanged() -> load();
            case Loaded(int request, List<String> loaded) -> {
                if (request == lastRequest) {
                    titles = loaded;
                    status = "Tasks: " + loaded.size();
                }
                yield Cmd.none();
            }
            case LoadFailed(int request, Exception cause) -> {
                if (request == lastRequest) {
                    status = "Problem: " + cause;
                }
                yield Cmd.none();
            }
            case WatchFailed(Exception cause) -> {
                watchProblem = " (not watched: " + cause + ")";
                yield Cmd.none();
            }
            case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                    when key == 'q' || (key == 'c' && modifiers.control()) -> Cmd.quit();
            default -> Cmd.none();
        };
    }

    @Override
    public void render(ScreenBuffer screen) {
        screen.putString(0, 0, status + watchProblem, Style.DEFAULT.withBold(true));
        for (int row = 0; row < titles.size(); row++) {
            screen.putString(0, row + 1, "[ ] " + titles.get(row), Style.DEFAULT);
        }
    }

    // @start region="send-messages-from-another-thread-watch"
    static void watch(Path file, EventLoop loop) {
        Path folder = file.toAbsolutePath().getParent();
        try (WatchService watcher = folder.getFileSystem().newWatchService()) {
            folder.register(watcher,
                    StandardWatchEventKinds.ENTRY_CREATE,
                    StandardWatchEventKinds.ENTRY_MODIFY);
            boolean open = loop.post(new FileChanged());
            while (open) {
                WatchKey key = watcher.take();
                key.pollEvents();
                key.reset();
                open = loop.post(new FileChanged());
            }
        } catch (IOException e) {
            loop.post(new WatchFailed(e));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
    // @end

    // @start region="send-messages-from-another-thread-main"
    public static void main(String[] args) throws IOException {
        Path file = Path.of("tasks.txt");
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            Thread watcher = Thread.ofVirtual().start(() -> watch(file, loop));
            try {
                loop.run(new WatchTasks(file));
            } finally {
                watcher.interrupt();
            }
        }
    }
    // @end
}

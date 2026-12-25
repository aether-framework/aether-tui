package de.splatgames.aether.tui.examples.docs.background;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;

import java.util.List;
import java.util.concurrent.Callable;

final class ReloadTasks implements Program {

    private final Callable<List<String>> source;
    private List<String> titles = List.of();
    private String status = "r: load";

    ReloadTasks(Callable<List<String>> source) {
        this.source = source;
    }

    // @start region="load-data-in-the-background-reload"
    record Loaded(int request, List<String> titles) implements Msg { }

    record LoadFailed(int request, Exception cause) implements Msg { }

    private int lastRequest;

    private Cmd load() {
        int request = ++lastRequest;
        status = "Loading, request " + request;
        return Cmd.run(source,
                loaded -> new Loaded(request, loaded),
                cause -> new LoadFailed(request, cause));
    }

    private void show(Loaded loaded) {
        if (loaded.request() == lastRequest) {
            titles = loaded.titles();
            status = "Answer " + loaded.request();
        }
    }
    // @end

    @Override
    public Cmd update(Msg msg) {
        return switch (msg) {
            case Loaded loaded -> {
                show(loaded);
                yield Cmd.none();
            }
            case LoadFailed(int request, Exception cause) -> {
                if (request == lastRequest) {
                    status = "Cannot load: " + cause;
                }
                yield Cmd.none();
            }
            case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers)) -> {
                if (key == 'r') {
                    yield load();
                }
                yield key == 'q' || (key == 'c' && modifiers.control()) ? Cmd.quit() : Cmd.none();
            }
            default -> Cmd.none();
        };
    }

    @Override
    public void render(ScreenBuffer screen) {
        screen.putString(0, 0, status, Style.DEFAULT.withBold(true));
        for (int row = 0; row < titles.size(); row++) {
            screen.putString(0, row + 1, "[ ] " + titles.get(row), Style.DEFAULT);
        }
    }
}

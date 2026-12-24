package de.splatgames.aether.tui.examples.docs.spinner;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.widgets.Spinner;

import java.util.List;
import java.util.concurrent.Callable;

final class LoadingView implements View {

    record Loaded(List<String> titles) implements Msg { }

    record LoadFailed(Exception cause) implements Msg { }

    private final Callable<List<String>> source;
    private String status = "Loading tasks.txt";

    LoadingView(Callable<List<String>> source) {
        this.source = source;
    }

    // @start region="show-that-work-is-in-progress-view"
    private final Spinner spinner = new Spinner(Spinner.Frames.LINE);

    @Override
    public Cmd onEnter(ViewContext context) {
        return Cmd.batch(
                spinner.start(),
                Cmd.run(source, Loaded::new, LoadFailed::new));
    }

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Loaded(List<String> titles) -> finish(titles.size() + " tasks");
            case LoadFailed(Exception cause) -> finish("Cannot load: " + cause);
            case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                    when key == 'q' || (key == 'c' && modifiers.control()) ->
                    DispatchResult.consumed(Cmd.quit());
            default -> spinner.handle(msg);
        };
    }

    private DispatchResult finish(String text) {
        spinner.stop();
        status = text;
        return DispatchResult.consumed();
    }
    // @end

    // @start region="show-that-work-is-in-progress-render"
    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        screen.fill(0, 0, screen.width(), screen.height(),
                new Cell(" ", theme.baseStyle()));
        int x = 0;
        if (spinner.isRunning()) {
            int width = Math.min(spinner.frames().width(), screen.width());
            int height = Math.min(1, screen.height());
            spinner.render(screen, new Region(0, 0, width, height), theme);
            x = width + 1;
        }
        screen.putString(x, 0, status, theme.baseStyle());
    }
    // @end

    // @start region="show-that-work-is-in-progress-cover"
    @Override
    public Cmd onSuspend() {
        spinner.suspend();
        return Cmd.none();
    }

    @Override
    public Cmd onResume() {
        return spinner.resume();
    }

    @Override
    public Cmd onExit() {
        spinner.stop();
        return spinner.resume();
    }
    // @end
}

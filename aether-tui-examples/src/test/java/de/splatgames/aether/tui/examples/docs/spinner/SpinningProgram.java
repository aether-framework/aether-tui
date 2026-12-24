package de.splatgames.aether.tui.examples.docs.spinner;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.widgets.Spinner;

final class SpinningProgram implements Program {

    private final Spinner spinner = new Spinner(Spinner.Frames.LINE);

    @Override
    public Cmd init() {
        return spinner.start();
    }

    // @start region="show-that-work-is-in-progress-program"
    @Override
    public Cmd update(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                    when key == 'q' || (key == 'c' && modifiers.control()) ->
                    Cmd.quit();
            default -> spinner.handle(msg)
                    instanceof DispatchResult.Consumed(Cmd next)
                    ? next : Cmd.none();
        };
    }
    // @end

    @Override
    public void render(ScreenBuffer screen) {
        spinner.render(screen, new Region(0, 0, 1, 1), AetherContext.current().theme());
    }
}

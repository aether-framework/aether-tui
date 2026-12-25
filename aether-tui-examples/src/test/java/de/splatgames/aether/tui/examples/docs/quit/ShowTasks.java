package de.splatgames.aether.tui.examples.docs.quit;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.core.Program;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;

final class ShowTasks implements Program {

    // @start region="quit-a-program-plain"
    @Override
    public Cmd update(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent.CharKey(int key, Modifiers modifiers))
                    when key == 'q' || (key == 'c' && modifiers.control()) ->
                    Cmd.quit();
            default -> Cmd.none();
        };
    }
    // @end

    @Override
    public void render(ScreenBuffer screen) {
        screen.putString(0, 0, "[ ] Buy milk", Style.DEFAULT);
    }
}

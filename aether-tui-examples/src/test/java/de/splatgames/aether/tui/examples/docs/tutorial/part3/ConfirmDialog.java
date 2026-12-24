package de.splatgames.aether.tui.examples.docs.tutorial.part3;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.TextWidth;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Layout;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;

// @start region="tutorial-3-dialog"
public final class ConfirmDialog implements View {

    private static final KeyEvent Y = new KeyEvent.CharKey('y', Modifiers.NONE);
    private static final KeyEvent N = new KeyEvent.CharKey('n', Modifiers.NONE);
    private static final KeyEvent ESCAPE =
            new KeyEvent.SpecialKey(SpecialKeyType.ESCAPE, Modifiers.NONE);

    private final String question;
    private final Runnable onYes;
    private ViewContext context;

    public ConfirmDialog(String question, Runnable onYes) {
        this.question = question;
        this.onYes = onYes;
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        this.context = context;
        return Cmd.none();
    }

    @Override
    public boolean isOpaque() {
        return false;
    }

    @Override
    public DispatchResult handle(Msg msg) {
        if (!(msg instanceof Msg.Input(KeyEvent key))) {
            return DispatchResult.ignored();
        }
        if (key.equals(TaskView.CTRL_C)) {
            return DispatchResult.consumed(Cmd.quit());
        }
        if (key.equals(Y)) {
            context.close();
            onYes.run();
        } else if (key.equals(N) || key.equals(ESCAPE)) {
            context.close();
        }
        return DispatchResult.consumed();
    }
// @end

    // @start region="tutorial-3-dialog-render"
    @Override
    public void render(ScreenBuffer screen) {
        Style style = AetherContext.current().theme().baseStyle().withReverse(true);
        String keys = "y: delete  n: keep";
        int wanted = Math.max(TextWidth.of(question), TextWidth.of(keys)) + 4;
        int width = Math.min(screen.width(), wanted);
        ScreenBuffer box = new ScreenBuffer(width, 2);
        box.fill(0, 0, width, 2, new Cell(" ", style));
        box.putString(2, 0, question, style);
        box.putString(2, 1, keys, style);
        Layout.drawCentered(screen, box.toFrame());
    }
    // @end
}

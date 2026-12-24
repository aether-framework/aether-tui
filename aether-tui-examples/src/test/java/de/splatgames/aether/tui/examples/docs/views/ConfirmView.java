package de.splatgames.aether.tui.examples.docs.views;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.CharKey;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKey;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.TextWidth;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Keymap;
import de.splatgames.aether.tui.view.Layout;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;

import java.util.function.Supplier;

/** A question that only y answers with yes. */
public final class ConfirmView implements View {

    // @start region="ask-a-question-in-a-dialog-keys"
    private final Keymap<Supplier<Cmd>> keys = new Keymap<>();
    private final String question;
    private ViewContext context;

    public ConfirmView(String question, Runnable onYes) {
        this.question = question;
        Modifiers none = Modifiers.NONE;
        keys.bind(new CharKey('y', none), "yes", () -> close(onYes));
        keys.bind(new CharKey('n', none), "no", () -> close(() -> { }));
        keys.bind(new SpecialKey(SpecialKeyType.ESCAPE, none), "no",
                () -> close(() -> { }));
        keys.bind(new CharKey('c', Modifiers.CONTROL), "quit", Cmd::quit);
    }

    private Cmd close(Runnable answer) {
        context.close();
        answer.run();
        return Cmd.none();
    }

    @Override
    public DispatchResult handle(Msg msg) {
        return msg instanceof Msg.Input(KeyEvent key)
                ? Keymap.dispatch(keys, key)
                : DispatchResult.ignored();
    }
    // @end

    // @start region="ask-a-question-in-a-dialog-render"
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
    public void render(ScreenBuffer screen) {
        Style style = AetherContext.current().theme().baseStyle()
                .withReverse(true);
        String help = "y: yes  Esc: no";
        int width = Math.max(TextWidth.of(question), help.length()) + 2;
        ScreenBuffer box = new ScreenBuffer(width, 2);
        box.fill(0, 0, width, 2, new Cell(" ", style));
        box.putString(1, 0, question, style);
        box.putString(1, 1, help, style);
        Layout.drawCentered(screen, box.toFrame());
    }
    // @end
}

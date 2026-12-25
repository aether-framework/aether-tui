package de.splatgames.aether.tui.examples.docs.views;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKey;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Keymap;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;

import java.util.function.Supplier;

/** A screen of its own with one setting. */
// @start region="switch-between-screens-settings"
public final class SettingsView implements View {

    private final Keymap<Supplier<Cmd>> keys = new Keymap<>();
    private boolean showDone = true;
    private ViewContext context;

    public SettingsView() {
        keys.bind(new KeyEvent.CharKey(' ', Modifiers.NONE), "change",
                this::toggle);
        keys.bind(new SpecialKey(SpecialKeyType.ESCAPE, Modifiers.NONE),
                "back", this::close);
        keys.bind(new KeyEvent.CharKey('c', Modifiers.CONTROL), "quit",
                Cmd::quit);
    }

    public boolean showDone() {
        return showDone;
    }

    private Cmd toggle() {
        showDone = !showDone;
        return Cmd.none();
    }

    private Cmd close() {
        context.close();
        return Cmd.none();
    }
    // @end

    @Override
    public Cmd onEnter(ViewContext context) {
        this.context = context;
        return Cmd.none();
    }

    @Override
    public DispatchResult handle(Msg msg) {
        return msg instanceof Msg.Input(KeyEvent key)
                ? Keymap.dispatch(keys, key)
                : DispatchResult.ignored();
    }

    @Override
    public void render(ScreenBuffer screen) {
        Style style = AetherContext.current().theme().baseStyle();
        screen.fill(0, 0, screen.width(), screen.height(), new Cell(" ", style));
        screen.putString(0, 0, "Settings", style.withBold(true));
        screen.putString(0, 1, (showDone ? "[x]" : "[ ]") + " Show done tasks", style);
        screen.putString(0, 3, "Space: change  Esc: back", style);
    }
}

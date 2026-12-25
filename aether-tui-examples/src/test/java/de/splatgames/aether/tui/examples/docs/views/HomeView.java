package de.splatgames.aether.tui.examples.docs.views;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Keymap;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;

import java.util.List;
import java.util.function.Supplier;

/** A list of tasks that opens the settings and follows them. */
public final class HomeView implements View {

    // @start region="switch-between-screens-home"
    private final SettingsView settings = new SettingsView();
    private final Keymap<Supplier<Cmd>> keys = new Keymap<>();
    private List<String> shown = List.of();
    private ViewContext context;

    public HomeView() {
        keys.bind(new KeyEvent.FunctionKey(2, Modifiers.NONE), "settings",
                this::openSettings);
        keys.bind(new KeyEvent.CharKey('c', Modifiers.CONTROL), "quit",
                Cmd::quit);
    }

    private Cmd openSettings() {
        context.stack().push(settings);
        return Cmd.none();
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        this.context = context;
        return onResume();
    }

    @Override
    public Cmd onResume() {
        shown = settings.showDone()
                ? List.of("[ ] Buy milk", "[x] Call Ada")
                : List.of("[ ] Buy milk");
        return Cmd.none();
    }
    // @end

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
        screen.putString(0, 0, "Tasks", style.withBold(true));
        for (int row = 0; row < shown.size(); row++) {
            screen.putString(0, row + 1, shown.get(row), style);
        }
        screen.putString(0, 3, "F2: settings  Ctrl+C: quit", style);
    }
}

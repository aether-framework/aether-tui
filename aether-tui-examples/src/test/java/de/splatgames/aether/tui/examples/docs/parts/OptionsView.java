package de.splatgames.aether.tui.examples.docs.parts;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;

/** Two checkboxes and a line that says what is chosen. */
public final class OptionsView implements View {

    private static final KeyEvent CTRL_C =
            new KeyEvent.CharKey('c', Modifiers.CONTROL);

    // @start region="write-your-own-widget-use"
    private final Checkbox done =
            new Checkbox("Show done tasks", checked -> say("done", checked));
    private final Checkbox names =
            new Checkbox("Show names", checked -> say("names", checked));
    private final FocusRing focus = new FocusRing();
    private String status = "";

    private Cmd say(String name, boolean checked) {
        status = name + (checked ? " on" : " off");
        return Cmd.none();
    }

    @Override
    public Cmd onEnter(ViewContext context) {
        return focus.isEmpty()
                ? Cmd.batch(focus.add(done), focus.add(names))
                : Cmd.none();
    }

    @Override
    public void render(ScreenBuffer screen) {
        Theme theme = AetherContext.current().theme();
        int width = screen.width();
        screen.fill(0, 0, width, screen.height(),
                new Cell(" ", theme.baseStyle()));
        done.render(screen, new Region(0, 0, width, 1), theme);
        names.render(screen, new Region(0, 1, width, 1), theme);
        screen.putString(0, 2, status, theme.baseStyle());
    }
    // @end

    @Override
    public DispatchResult handle(Msg msg) {
        return switch (msg) {
            case Msg.Input(KeyEvent key) when key.equals(CTRL_C) ->
                    DispatchResult.consumed(Cmd.quit());
            case Msg.Input(var event) -> focus.dispatch(event);
            default -> DispatchResult.ignored();
        };
    }
}

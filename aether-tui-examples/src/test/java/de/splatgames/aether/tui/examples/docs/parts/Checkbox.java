package de.splatgames.aether.tui.examples.docs.parts;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.Focusable;
import de.splatgames.aether.tui.view.Region;

import java.util.function.Function;

/** A box that Space checks and clears. */
// @start region="write-your-own-widget-keys"
public final class Checkbox implements Focusable {

    private static final KeyEvent SPACE =
            new KeyEvent.CharKey(' ', Modifiers.NONE);

    private final String label;
    private final Function<Boolean, Cmd> onChange;
    private boolean checked;
    private boolean focused;

    public Checkbox(String label, Function<Boolean, Cmd> onChange) {
        this.label = label;
        this.onChange = onChange;
    }

    @Override
    public DispatchResult handleKey(KeyEvent key) {
        if (!key.equals(SPACE)) {
            return DispatchResult.ignored();
        }
        checked = !checked;
        return DispatchResult.consumed(onChange.apply(checked));
    }
    // @end

    // @start region="write-your-own-widget-render"
    @Override
    public Cmd onFocusGained() {
        focused = true;
        return Cmd.none();
    }

    @Override
    public Cmd onFocusLost() {
        focused = false;
        return Cmd.none();
    }

    public void render(ScreenBuffer screen, Region region, Theme theme) {
        if (region.isEmpty()) {
            return;
        }
        Style style = theme.baseStyle().withReverse(focused);
        ScreenBuffer row = new ScreenBuffer(region.width(), 1);
        row.fill(0, 0, region.width(), 1, new Cell(" ", theme.baseStyle()));
        row.putString(0, 0, (checked ? "[x] " : "[ ] ") + label, style);
        screen.draw(region.x(), region.y(), row.toFrame());
    }
    // @end
}

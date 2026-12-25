package de.splatgames.aether.tui.examples.docs.mouse;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.Hoverable;
import de.splatgames.aether.tui.view.Region;

import java.util.function.Supplier;

/** A text that is highlighted under the pointer and can be clicked. */
// @start region="react-to-the-mouse-button"
final class Button implements Hoverable {

    private final String label;
    private final Supplier<Cmd> action;
    private Region area = new Region(0, 0, 0, 0);
    private boolean hovered;

    Button(String label, Supplier<Cmd> action) {
        this.label = label;
        this.action = action;
    }

    @Override
    public boolean contains(int x, int y) {
        return area.contains(x, y);
    }

    @Override
    public Cmd onHoverEnter() {
        hovered = true;
        return Cmd.none();
    }

    @Override
    public Cmd onHoverExit() {
        hovered = false;
        return Cmd.none();
    }

    @Override
    public Cmd onClick(MouseEvent event) {
        return event.button() == MouseEvent.Button.LEFT
                ? action.get() : Cmd.none();
    }

    void render(ScreenBuffer screen, int x, int y, Theme theme) {
        Style style = theme.baseStyle().withReverse(hovered);
        int end = screen.putString(x, y, label, style);
        area = new Region(x, y, end - x, 1);
    }
}
// @end

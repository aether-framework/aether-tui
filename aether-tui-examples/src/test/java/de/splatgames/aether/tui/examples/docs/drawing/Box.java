package de.splatgames.aether.tui.examples.docs.drawing;

import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;

/** Draws the border of a rectangle. */
// @start region="draw-on-the-screen-box"
final class Box {

    private Box() {
    }

    /** Draws a border; the space inside it is not changed. */
    static void draw(ScreenBuffer screen, int x, int y,
            int width, int height, Style style) {
        if (width < 2 || height < 2) {
            return;
        }
        int right = x + width - 1;
        int bottom = y + height - 1;
        String line = "─".repeat(width - 2);
        screen.putString(x, y, "┌" + line + "┐", style);
        screen.putString(x, bottom, "└" + line + "┘", style);
        Cell side = new Cell("│", style);
        screen.fill(x, y + 1, 1, height - 2, side);
        screen.fill(right, y + 1, 1, height - 2, side);
    }
}
// @end

package de.splatgames.aether.tui.examples.docs.spinner;

import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;

final class ProgressBar {

    private ProgressBar() {
    }

    // @start region="show-that-work-is-in-progress-bar"
    static void draw(ScreenBuffer screen, int y, int done, int total, Style style) {
        int percent = total == 0 ? 100 : (int) (100L * done / total);
        String text = " " + percent + " %";
        int width = Math.max(0, Math.min(40, screen.width() - text.length() - 2));
        int filled = width * percent / 100;
        screen.putString(0, y,
                "[" + "#".repeat(filled) + ".".repeat(width - filled) + "]" + text,
                style);
    }
    // @end
}

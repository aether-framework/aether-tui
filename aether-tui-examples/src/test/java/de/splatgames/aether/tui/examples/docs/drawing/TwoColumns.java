package de.splatgames.aether.tui.examples.docs.drawing;

import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;

import java.util.List;
import java.util.Locale;

/** Draws a name and a date side by side, once with String.format and once by columns. */
final class TwoColumns {

    record Task(String title, String due) {
    }

    private TwoColumns() {
    }

    static void drawByLength(ScreenBuffer screen, List<Task> tasks, Style style) {
        // @start region="how-wide-text-is-format"
        for (int row = 0; row < tasks.size(); row++) {
            Task task = tasks.get(row);
            String line = String.format(
                    Locale.ROOT, "%-16s%s", task.title(), task.due());
            screen.putString(0, row, line, style);
        }
        // @end
    }

    static void drawByColumns(ScreenBuffer screen, List<Task> tasks, Style style) {
        // @start region="how-wide-text-is-columns"
        for (int row = 0; row < tasks.size(); row++) {
            Task task = tasks.get(row);
            String line = Columns.pad(task.title(), 16) + task.due();
            screen.putString(0, row, line, style);
        }
        // @end
    }
}

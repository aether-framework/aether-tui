package de.splatgames.aether.tui.examples.docs.longtext;

import de.splatgames.aether.tui.examples.docs.drawing.Columns;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.view.Region;

import java.util.ArrayList;
import java.util.List;

/** Shows the last lines of a long text and scrolls in it. */
// @start region="show-long-text-class"
public final class ScrollText {

    private static final int KEPT = 1_000;
    private static final int LONGEST = 2_000;

    /** A row of the screen, and the number of the line it is from. */
    private record Row(long line, String text) {
    }

    private final List<String> lines = new ArrayList<>();
    private List<Row> rows = List.of();
    private long firstLine;
    private int width;
    private int height;
    private int top;
    private boolean changed;
    private boolean following = true;

    /** Adds a line at the end, and drops the oldest one of too many. */
    public void add(String line) {
        lines.add(Columns.cut(line, LONGEST));
        if (lines.size() > KEPT) {
            lines.removeFirst();
            firstLine++;
        }
        changed = true;
    }

    /** Scrolls, and says whether the key was used. */
    public boolean handleKey(KeyEvent event) {
        if (!(event instanceof KeyEvent.SpecialKey(
                SpecialKeyType key, var modifiers)) || !modifiers.isNone()) {
            return false;
        }
        int page = Math.max(1, height - 1);
        switch (key) {
            case UP -> scrollTo(top - 1);
            case DOWN -> scrollTo(top + 1);
            case PAGE_UP -> scrollTo(top - page);
            case PAGE_DOWN -> scrollTo(top + page);
            case HOME -> scrollTo(0);
            case END -> scrollTo(rows.size());
            default -> {
                return false;
            }
        }
        return true;
    }

    private void scrollTo(int row) {
        int last = Math.max(0, rows.size() - height);
        top = Math.clamp(row, 0, last);
        following = top == last;
    }

    /** Splits all lines again and keeps the row at the top in its place. */
    private void wrap() {
        long line = top < rows.size() ? rows.get(top).line() : firstLine;
        int inside = 0;
        while (inside < top && top < rows.size()
                && rows.get(top - inside - 1).line() == line) {
            inside++;
        }
        List<Row> wrapped = new ArrayList<>();
        int start = 0;
        for (int index = 0; index < lines.size(); index++) {
            long number = firstLine + index;
            List<String> parts = Wrap.lines(lines.get(index), width);
            if (number == line) {
                start = wrapped.size() + Math.min(inside, parts.size() - 1);
            }
            for (String part : parts) {
                wrapped.add(new Row(number, part));
            }
        }
        rows = wrapped;
        scrollTo(following ? rows.size() : start);
    }

    public void render(ScreenBuffer screen, Region region, Style style) {
        if (changed || region.width() != width || region.height() != height) {
            changed = false;
            width = region.width();
            height = region.height();
            wrap();
        }
        Cell blank = new Cell(" ", style);
        screen.fill(region.x(), region.y(), width, height, blank);
        int shown = Math.min(height, rows.size() - top);
        for (int row = 0; row < shown; row++) {
            screen.putString(region.x(), region.y() + row,
                    rows.get(top + row).text(), style);
        }
    }
}
// @end

package de.splatgames.aether.tui.examples.docs.drawing;

import de.splatgames.aether.tui.render.TextWidth;

import java.text.BreakIterator;
import java.util.Locale;

/** Cuts and fills text by columns of the screen. */
// @start region="how-wide-text-is-pad"
public final class Columns {

    private Columns() {
    }

    /** The longest start of the text that fits into the columns. */
    public static String cut(String text, int columns) {
        BreakIterator characters =
                BreakIterator.getCharacterInstance(Locale.ROOT);
        characters.setText(text);
        int end = 0;
        int used = 0;
        for (int next = characters.next();
                next != BreakIterator.DONE; next = characters.next()) {
            used += TextWidth.of(text.substring(end, next));
            if (used > columns) {
                break;
            }
            end = next;
        }
        return text.substring(0, end);
    }

    /** The text, cut or filled with spaces to exactly these columns. */
    public static String pad(String text, int columns) {
        String shown = cut(text, columns);
        return shown + " ".repeat(columns - TextWidth.of(shown));
    }
}
// @end

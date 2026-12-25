package de.splatgames.aether.tui.examples.docs.untrusted;

/** Prepares text of strangers for a place that is not the screen of a program. */
// @start region="show-text-you-do-not-trust-clean"
public final class PlainText {

    private PlainText() {
    }

    /** One line without control characters, at most this many characters. */
    public static String clean(String text, int limit) {
        StringBuilder line = new StringBuilder();
        text.codePoints().limit(limit).forEach(character -> {
            int type = Character.getType(character);
            boolean printable = type != Character.CONTROL
                    && type != Character.SURROGATE
                    && type != Character.LINE_SEPARATOR
                    && type != Character.PARAGRAPH_SEPARATOR
                    && !changesDirection(character);
            line.appendCodePoint(printable ? character : 0xFFFD);
        });
        return line.toString();
    }

    private static boolean changesDirection(int character) {
        return (character >= 0x202A && character <= 0x202E)
                || (character >= 0x2066 && character <= 0x2069);
    }
}
// @end

package de.splatgames.aether.tui.examples.docs.commands;

final class Printable {

    private Printable() {
    }

    // @start region="run-commands-from-the-shell-printable"
    /** One line without control characters, at most 200 characters long. */
    static String line(String text) {
        int[] characters = text.codePoints()
                .limit(200)
                .map(c -> Character.isISOControl(c) ? '?' : c)
                .toArray();
        return new String(characters, 0, characters.length);
    }
    // @end
}

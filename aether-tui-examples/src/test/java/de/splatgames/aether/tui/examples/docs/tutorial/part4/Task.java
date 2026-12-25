package de.splatgames.aether.tui.examples.docs.tutorial.part4;

// @start region="tutorial-4-task"
public record Task(String title, boolean done) {

    /** A title is one line of plain text, wherever it comes from. */
    public Task {
        title = title.replaceAll("\\p{Cc}+", " ").strip();
    }

    /** The task as one line of text: {@code [x] Buy milk}. */
    public String line() {
        return (done ? "[x] " : "[ ] ") + title;
    }

    /** Reads such a line. Other text is the title of an open task. */
    public static Task parse(String line) {
        if (line.startsWith("[x] ")) {
            return new Task(line.substring(4), true);
        }
        return new Task(line.startsWith("[ ] ") ? line.substring(4) : line, false);
    }
}
// @end

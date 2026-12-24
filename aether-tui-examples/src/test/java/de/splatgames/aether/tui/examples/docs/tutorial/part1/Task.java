package de.splatgames.aether.tui.examples.docs.tutorial.part1;

// @start region="tutorial-1-task"
public record Task(String title, boolean done) {

    /** The task as one line of text: {@code [x] Buy milk}. */
    public String line() {
        return (done ? "[x] " : "[ ] ") + title;
    }
}
// @end

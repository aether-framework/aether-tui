package de.splatgames.aether.tui.examples.docs.tutorial.part3;

public record Task(String title, boolean done) {

    /** The task as one line of text: {@code [x] Buy milk}. */
    public String line() {
        return (done ? "[x] " : "[ ] ") + title;
    }
}

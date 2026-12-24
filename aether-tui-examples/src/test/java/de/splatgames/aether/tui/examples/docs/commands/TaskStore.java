package de.splatgames.aether.tui.examples.docs.commands;

// @start region="run-commands-from-the-shell-store"
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/** The tasks, and the file with one task in each line. */
final class TaskStore {

    record Task(String title, boolean done) {

        @Override
        public String toString() {
            return (done ? "[x] " : "[ ] ") + title;
        }
    }

    private final List<Task> tasks = new ArrayList<>();
    private boolean changed;

    static TaskStore load(Path file) throws IOException {
        TaskStore store = new TaskStore();
        if (Files.exists(file)) {
            for (String line : Files.readAllLines(file)) {
                boolean done = line.startsWith("[x] ");
                boolean known = done || line.startsWith("[ ] ");
                String title = known ? line.substring(4) : line;
                store.tasks.add(new Task(title, done));
            }
        }
        return store;
    }

    /** Writes a second file and moves it, so no half file is left. */
    void saveIfChanged(Path file) throws IOException {
        if (changed) {
            Path next = file.resolveSibling(file.getFileName() + ".new");
            Files.write(next, tasks.stream().map(Task::toString).toList());
            Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
            changed = false;
        }
    }

    List<Task> all() {
        return List.copyOf(tasks);
    }

    /** A line break in a title would become two tasks in the file. */
    void add(String title) {
        tasks.add(new Task(title.replaceAll("\\p{Cc}+", " ").strip(), false));
        changed = true;
    }

    void markAsDone(int number) {
        String title = tasks.get(number - 1).title();
        tasks.set(number - 1, new Task(title, true));
        changed = true;
    }
}
// @end

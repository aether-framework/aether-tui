package de.splatgames.aether.tui.examples.docs.tutorial.part4;

import java.util.ArrayList;
import java.util.List;

public final class TaskList {

    private final List<Task> tasks = new ArrayList<>();
    // @start region="tutorial-4-loaded"
    private List<Task> before = List.of();
    private boolean loaded;

    public boolean isLoaded() {
        return loaded;
    }

    /** Whether the tasks were loaded and differ from that state. */
    public boolean isChanged() {
        return loaded && !tasks.equals(before);
    }

    public void load(List<Task> tasks) {
        this.tasks.clear();
        this.tasks.addAll(tasks);
        before = all();
        loaded = true;
    }
    // @end

    public List<Task> all() {
        return List.copyOf(tasks);
    }

    public void toggle(int index) {
        Task task = tasks.get(index);
        tasks.set(index, new Task(task.title(), !task.done()));
    }

    public void add(String title) {
        tasks.add(new Task(title, false));
    }

    public void remove(Task task) {
        tasks.remove(task);
    }
}

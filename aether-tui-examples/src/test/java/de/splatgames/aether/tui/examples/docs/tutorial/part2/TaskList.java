package de.splatgames.aether.tui.examples.docs.tutorial.part2;

import java.util.ArrayList;
import java.util.List;

public final class TaskList {

    private final List<Task> tasks = new ArrayList<>();

    public TaskList(List<Task> tasks) {
        this.tasks.addAll(tasks);
    }

    public List<Task> all() {
        return List.copyOf(tasks);
    }

    public void toggle(int index) {
        Task task = tasks.get(index);
        tasks.set(index, new Task(task.title(), !task.done()));
    }

    // @start region="tutorial-2-add"
    public void add(String title) {
        tasks.add(new Task(title, false));
    }
    // @end
}

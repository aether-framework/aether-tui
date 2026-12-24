package de.splatgames.aether.tui.examples.docs.tutorial.part1;

import java.util.ArrayList;
import java.util.List;

// @start region="tutorial-1-task-list"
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
}
// @end

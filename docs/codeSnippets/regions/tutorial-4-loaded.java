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

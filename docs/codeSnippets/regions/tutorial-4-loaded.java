private boolean loaded;

public boolean isLoaded() {
    return loaded;
}

public void load(List<Task> tasks) {
    this.tasks.clear();
    this.tasks.addAll(tasks);
    loaded = true;
}

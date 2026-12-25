public TaskView(TaskList tasks, Callable<List<Task>> loader) {
    this.tasks = tasks;
    this.loader = loader;
    commands = TaskCommands.create(tasks, answer -> status = answer);
    input.setPlaceholder("New task or /command");
    input.onSubmit(this::submit);
}

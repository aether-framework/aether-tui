private Cmd list(CommandContext context) {
    boolean onlyOpen = context.args().flag(OPEN);
    int n = 0;
    for (TaskStore.Task task : tasks.all()) {
        n++;
        if (!(onlyOpen && task.done())) {
            answer(context, n + " " + task);
        }
    }
    return Cmd.none();
}

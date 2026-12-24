private Cmd done(CommandContext context) throws CommandException {
    int number = context.args().value(NUMBER).orElseThrow();
    if (number < 1 || number > tasks.all().size()) {
        throw new CommandException(
                "there is no task " + number, context.args().path());
    }
    if (!tasks.all().get(number - 1).done()) {
        tasks.toggle(number - 1);
    }
    answer.accept("Task " + number + " is done");
    return Cmd.none();
}

private Cmd list(CommandContext context) {
    List<Task> all = tasks.all();
    if (context instanceof CommandContext.InteractiveInvocation) {
        long open = all.stream().filter(task -> !task.done()).count();
        answer.accept(open + " of " + all.size() + " tasks are open");
        return Cmd.none();
    }
    for (int i = 0; i < all.size(); i++) {
        answer.accept((i + 1) + " " + all.get(i).line());
    }
    return Cmd.none();
}

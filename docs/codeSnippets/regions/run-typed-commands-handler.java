private Cmd done(CommandContext context) throws CommandException {
    int n = context.args().value(number).orElseThrow();
    if (n < 1 || n > tasks.all().size()) {
        throw new CommandException("there is no task " + n);
    }
    tasks.markAsDone(n);
    answer(context, "done: " + tasks.all().get(n - 1).title());
    return Cmd.none();
}

private void answer(CommandContext context, String text) {
    String line = PlainText.clean(text, 200);
    switch (context) {
        case CommandContext.ProcessInvocation shell ->
                shell.out().println(line);
        case CommandContext.InteractiveInvocation _ ->
                screen.accept(line);
    }
}

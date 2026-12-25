CommandRegistry registry() {
    CommandRegistry registry = new CommandRegistry();
    registry.register(Command.named("add")
            .description("Add a task")
            .positional(TITLE).handler(this::add).build());
    registry.register(Command.named("done")
            .description("Mark a task as done")
            .positional(number).handler(this::done).build());
    registry.register(Command.named("list").alias("ls")
            .description("List the tasks")
            .option(OPEN).handler(this::list).build());
    registry.register(Command.named("import")
            .description("Add the tasks of a text file")
            .positional(FILE).handler(this::importFile).build());
    registry.register(Command.named("quit")
            .description("Leave the program")
            .handler(context -> Cmd.quit()).build());
    return registry;
}

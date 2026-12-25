static CommandSpec create(Consumer<String> plan) {
    return Command.named("plan")
            .description("Plan a task")
            .option(FIRST)
            .option(MINUTES)
            .option(DUE)
            .option(TAG)
            .positional(TITLE)
            .handler(context -> {
                plan.accept(read(context.args()));
                return Cmd.none();
            })
            .build();
}

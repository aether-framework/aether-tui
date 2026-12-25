private static final PositionalSpec.Single<String> NAME =
        PositionalSpec.single("name");

static CommandSpec create(Set<String> tags) {
    CommandSpec add = Command.named("add")
            .description("Add a tag")
            .positional(NAME)
            .handler(context -> {
                tags.add(context.args().value(NAME).orElseThrow());
                return Cmd.none();
            })
            .build();
    CommandSpec remove = Command.named("remove")
            .description("Remove a tag")
            .positional(NAME)
            .handler(context -> {
                tags.remove(context.args().value(NAME).orElseThrow());
                return Cmd.none();
            })
            .build();
    return Command.named("tag")
            .description("Change the tags")
            .subcommand(add)
            .subcommand(remove)
            .build();
}

private static final PositionalSpec.Rest<String> COMMAND =
        PositionalSpec.rest("command")
                .withDescription("the command to explain");

static CommandSpec create(CommandRegistry registry) {
    return Command.named("help")
            .description("Show help for all commands or for one")
            .positional(COMMAND)
            .handler(context -> {
                var words = context.args().values(COMMAND);
                var renderer = HelpRenderer.standard();
                HelpText help = words.isEmpty()
                        ? renderer.renderOverview(registry.commands())
                        : renderer.renderCommand(find(registry, words));
                switch (context) {
                    case CommandContext.ProcessInvocation shell ->
                            shell.out().print(help.plainText());
                    case CommandContext.InteractiveInvocation typed ->
                            typed.stack().push(new HelpView(help));
                }
                return Cmd.none();
            })
            .build();
}

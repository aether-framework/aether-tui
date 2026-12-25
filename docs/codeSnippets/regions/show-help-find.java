/** The commands that the words name, such as tag and add for "tag add". */
private static List<CommandSpec> find(
        CommandRegistry registry, List<String> words) throws CommandException {
    String first = words.getFirst();
    CommandSpec command = registry.resolve(first).orElseThrow(
            () -> new CommandException("unknown command '" + first + "'"));
    List<CommandSpec> path = new ArrayList<>(List.of(command));
    for (String word : words.subList(1, words.size())) {
        CommandSpec parent = path.getLast();
        if (parent.subcommands().isEmpty()) {
            break;
        }
        path.add(parent.subcommand(word).orElseThrow(
                () -> new CommandException("unknown subcommand '" + word
                        + "' for '" + parent.name() + "'")));
    }
    return path;
}

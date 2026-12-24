record Imported(List<String> titles) implements Msg {
}

record NotImported(String reason) implements Msg {
}

private Cmd importFile(CommandContext context) throws CommandException {
    Path file = context.args().value(FILE).orElseThrow();
    if (context instanceof CommandContext.InteractiveInvocation) {
        return Cmd.run(() -> Files.readAllLines(file),
                Imported::new,
                failure -> new NotImported("cannot read " + file));
    }
    try {
        List<String> titles = Files.readAllLines(file);
        titles.forEach(tasks::add);
        answer(context, titles.size() + " tasks added");
        return Cmd.none();
    } catch (IOException e) {
        throw new CommandException("cannot read " + file, e);
    }
}

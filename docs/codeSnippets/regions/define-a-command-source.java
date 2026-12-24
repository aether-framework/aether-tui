private final CommandRegistry registry;
private final CommandSource source;

EditCommands(CommandRegistry registry, Runnable save, Runnable close) {
    this.registry = registry;
    this.source = () -> List.of(
            command("save", "Save the file", save),
            command("close", "Close the file", close));
}

void fileOpened() {
    registry.registerAll(source);
}

void fileClosed() {
    registry.unregisterAll(source);
}

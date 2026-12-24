/** Draws once, without an event loop, and returns the screen as text. */
public static String draw(int columns, int rows, Consumer<ScreenBuffer> drawing) {
    var capabilities = new TerminalCapabilities(ColorDepth.TRUE_COLOR);
    var context = new AetherContext(capabilities, Theme.dark());
    var buffer = new ScreenBuffer(columns, rows);
    context.run(() -> drawing.accept(buffer));
    return text(buffer.toFrame());
}

/** The rows of a frame, without spaces and empty rows at the end. */
public static String text(Frame frame) {
    return IntStream.range(0, frame.height())
            .mapToObj(row -> frame.rowText(row).stripTrailing())
            .collect(Collectors.joining("\n"))
            .stripTrailing() + "\n";
}

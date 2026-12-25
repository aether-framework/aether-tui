static void run(Terminal terminal, Program program, boolean light)
        throws IOException {
    ColorDepth depth = terminal.capabilities().colorDepth();
    try (EventLoop loop = EventLoop.builder(terminal)
            .theme(themeFor(depth, light))
            .build()) {
        loop.run(program);
    }
}

public static void main(String[] args) throws IOException {
    logTo("tasks.log");
    try (Terminal terminal = Terminal.open();
            EventLoop loop = EventLoop.builder(terminal).build()) {
        loop.run(new LoggedTasks(Path.of("tasks.txt")));
    }
}

/** Takes the console away from java.util.logging and gives it a file. */
static void logTo(String file) throws IOException {
    FileHandler handler = new FileHandler(file, true);
    handler.setEncoding("UTF-8");
    handler.setFormatter(new SimpleFormatter());
    Logger root = Logger.getLogger("");
    for (Handler console : root.getHandlers()) {
        root.removeHandler(console);
    }
    root.addHandler(handler);
}

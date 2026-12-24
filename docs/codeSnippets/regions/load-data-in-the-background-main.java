public static void main(String[] args) throws IOException {
    Path file = Path.of("tasks.txt");
    try (Terminal terminal = Terminal.open();
            EventLoop loop = EventLoop.builder(terminal).build()) {
        loop.run(new LoadTasks(() -> Files.readAllLines(file)));
    }
}

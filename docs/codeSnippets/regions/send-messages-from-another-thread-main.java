public static void main(String[] args) throws IOException {
    Path file = Path.of("tasks.txt");
    try (Terminal terminal = Terminal.open();
            EventLoop loop = EventLoop.builder(terminal).build()) {
        Thread watcher = Thread.ofVirtual().start(() -> watch(file, loop));
        try {
            loop.run(new WatchTasks(file));
        } finally {
            watcher.interrupt();
        }
    }
}

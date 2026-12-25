public static void main(String[] args) {
    try (Terminal terminal = Terminal.open();
            EventLoop loop = EventLoop.builder(terminal).build()) {
        loop.run(new FailingTasks());
    } catch (IOException | RuntimeException e) {
        e.printStackTrace();
        System.exit(1);
    }
}

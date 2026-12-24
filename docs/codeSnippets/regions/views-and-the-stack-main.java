public static void main(String[] args) throws IOException {
    ViewStack stack = new ViewStack();
    stack.push(new TasksView());
    try (Terminal terminal = Terminal.open();
            EventLoop loop = EventLoop.builder(terminal).build()) {
        loop.run(stack);
    }
}

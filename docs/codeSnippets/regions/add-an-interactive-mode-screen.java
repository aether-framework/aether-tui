private static int openScreen() throws IOException {
    TaskStore tasks = TaskStore.load(FILE);
    ViewStack stack = new ViewStack();
    stack.push(new TasksView(tasks));
    Terminal terminal;
    try {
        terminal = Terminal.open();
    } catch (IOException e) {
        System.err.println("error: no terminal for the screen: "
                + PlainText.clean(e.getMessage(), 200));
        System.err.println(
                "Name a command instead, such as: tasks list");
        return 2;
    }
    try (terminal; EventLoop loop = EventLoop.builder(terminal).build()) {
        loop.run(stack);
    }
    tasks.saveIfChanged(FILE);
    long open = tasks.all().stream()
            .filter(task -> !task.done())
            .count();
    System.out.println(open + " open tasks");
    return 0;
}

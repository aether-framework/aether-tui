stack.push(new TaskView(tasks, () -> {
    Thread.sleep(3000);
    return file.read();
}));

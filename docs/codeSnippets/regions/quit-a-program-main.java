public static void main(String[] args) {
    Path file = Path.of("tasks.txt");
    try {
        EditTasks program = new EditTasks(Files.readAllLines(file));
        try (Terminal terminal = Terminal.open();
                EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(program);
        }
        if (program.save()) {
            write(file, program.titles());
            System.out.println("Saved " + program.titles().size() + " tasks.");
        }
    } catch (IOException e) {
        System.err.println("tasks: " + e);
        System.exit(1);
    }
}

static void write(Path file, List<String> titles) throws IOException {
    Path next = file.resolveSibling(file.getFileName() + ".new");
    Files.write(next, titles);
    Files.move(next, file, StandardCopyOption.REPLACE_EXISTING);
}

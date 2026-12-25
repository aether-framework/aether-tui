static void run(Terminal terminal, Path file, List<String> editor)
        throws IOException, InterruptedException {
    boolean again = true;
    while (again) {
        ExternalEditor program = new ExternalEditor(Files.readAllLines(file));
        try (EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(program);
        }
        again = program.edit();
        if (again) {
            new ProcessBuilder(editor).inheritIO().start().waitFor();
        }
    }
}

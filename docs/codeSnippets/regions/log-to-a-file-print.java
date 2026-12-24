/** Runs the program while everything that is printed goes to a file. */
static void runQuietly(EventLoop loop, Program program, Path file)
        throws IOException {
    PrintStream out = System.out;
    PrintStream err = System.err;
    try (var log = new PrintStream(new FileOutputStream(file.toFile(), true),
            true, StandardCharsets.UTF_8)) {
        System.setOut(log);
        System.setErr(log);
        loop.run(program);
    } finally {
        System.setOut(out);
        System.setErr(err);
    }
}

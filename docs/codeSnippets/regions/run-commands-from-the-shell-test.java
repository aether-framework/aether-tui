@TempDir
Path folder;

private final ByteArrayOutputStream out = new ByteArrayOutputStream();
private final ByteArrayOutputStream err = new ByteArrayOutputStream();

private int tasks(String... args) {
    return TasksCli.run(folder.resolve("tasks.txt"), List.of(args),
            new PrintStream(out, true, UTF_8),
            new PrintStream(err, true, UTF_8));
}

@Test
void anUnknownNumberIsAnError() {
    assertEquals(0, tasks("add", "Buy", "milk"));
    assertEquals(2, tasks("done", "7"));
    assertTrue(err.toString(UTF_8).startsWith("error: there is no task 7"));
}

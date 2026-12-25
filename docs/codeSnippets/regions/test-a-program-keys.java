private static final String DOWN = "\u001b[B";
private static final String CTRL_C = "\u0003";

@Test
void marksATaskAndQuits() {
    ViewStack program = new ViewStack();
    program.push(new TaskView(() -> List.of("Buy milk", "Call Ada")));

    try (ProgramRun run = ProgramRun.start(program, 40, 6)) {
        run.await("[ ] Call Ada");
        run.type(DOWN + " ");
        run.await("[x] Call Ada");

        run.type(CTRL_C);
        run.awaitEnd();
        assertFalse(run.terminal().isRaw());
    }
}

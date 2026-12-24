@Test
void cutsTheTitlesAfterTheWindowGotSmaller() {
    ViewStack program = new ViewStack();
    program.push(new TaskView(() -> List.of("Water the plants")));

    try (ProgramRun run = ProgramRun.start(program, 40, 6)) {
        run.await("[ ] Water the plants");
        run.terminal().resize(9, 6);
        run.await(screen -> screen.startsWith("[ ] Water\n"), "a cut title");
    }
}

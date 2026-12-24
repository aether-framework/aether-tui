@Test
void showsThatTheTasksAreLoading() {
    var file = new CompletableFuture<List<String>>();
    ViewStack program = new ViewStack();
    program.push(new TaskView(file::get));

    try (ProgramRun run = ProgramRun.start(program, 40, 6)) {
        run.await("Loading");
        file.complete(List.of("Buy milk"));
        run.await("[ ] Buy milk");
    }
}

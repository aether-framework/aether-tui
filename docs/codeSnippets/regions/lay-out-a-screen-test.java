@Test
void thePanesFollowTheWindow() throws IOException {
    ViewStack stack = new ViewStack();
    stack.push(new PanesView());
    try (ProgramRun run = ProgramRun.start(stack, 45, 5)) {
        assertEquals(Screens.expected("parts/panes-wide.txt"),
                run.await("Ada"));
        run.terminal().resize(24, 5);
        assertEquals(Screens.expected("parts/panes-narrow.txt"),
                run.await(shown -> !shown.contains("Ada"), "one pane"));
        run.terminal().resize(24, 3);
        run.await("Window too small");
    }
}

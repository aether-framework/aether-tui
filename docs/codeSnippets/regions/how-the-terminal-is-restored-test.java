@Test
void aFailureRestoresTheTerminal() {
    MemoryTerminal terminal = new MemoryTerminal(40, 5);
    terminal.type("f");
    try (terminal; EventLoop loop = EventLoop.builder(terminal).build()) {
        var thrown = assertThrows(IllegalStateException.class,
                () -> loop.run(new FailingTasks()));
        assertEquals("task 7 has no title", thrown.getMessage());
    }
    assertFalse(terminal.isRaw());
    assertTrue(terminal.written().contains("\u001b[?1049l"));
}

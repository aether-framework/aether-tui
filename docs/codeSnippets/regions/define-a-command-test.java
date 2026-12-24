@Test
void addTakesAllWordsAsOneTitle() throws CommandException {
    TaskStore tasks = new TaskStore();
    CommandRegistry registry = new CommandRegistry();
    registry.register(AddCommand.create(tasks));

    Cmd effect = registry.execute(
            List.of("add", "Buy", "milk"), System.out, System.err);

    assertEquals(Cmd.none(), effect);
    assertEquals("[ ] Buy milk", tasks.all().getFirst().toString());
}

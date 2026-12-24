@Test
void aFailureKeepsTheTasks() {
    ReloadView view = new ReloadView(List::of);
    Model loading = new Model(List.of("Buy milk"), true, "");

    Next<Model> next = view.update(loading, new Event.Failed("no file"));

    assertEquals(new Model(List.of("Buy milk"), false, "no file"),
            next.model());
    assertEquals(Cmd.none(), next.command());
}

@Test
void cutsLongTitlesInASmallWindow() {
    stack.push(new TaskView(List::of));
    Cmd _ = stack.init();
    send(new TaskView.Loaded(List.of("Water the plants")));

    assertEquals("""
            [ ] Water
            Space: do
            """, Screens.draw(9, 2, stack::render));
    assertEquals("\n", Screens.draw(0, 0, stack::render));
}

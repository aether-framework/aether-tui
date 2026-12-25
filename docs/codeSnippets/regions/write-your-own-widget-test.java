@Test
void spaceChecksTheBoxAndTheTextStaysInTheRegion() {
    Checkbox box = new Checkbox("Show done tasks", checked -> Cmd.none());
    KeyEvent space = new KeyEvent.CharKey(' ', Modifiers.NONE);
    KeyEvent enter = new KeyEvent.SpecialKey(
            KeyEvent.SpecialKeyType.ENTER, Modifiers.NONE);

    assertTrue(box.handleKey(space).isConsumed());
    assertFalse(box.handleKey(enter).isConsumed());

    Region region = new Region(2, 0, 9, 1);
    String screen = Screens.draw(20, 1,
            buffer -> box.render(buffer, region, Theme.dark()));
    assertEquals("  [x] Show\n", screen);
}

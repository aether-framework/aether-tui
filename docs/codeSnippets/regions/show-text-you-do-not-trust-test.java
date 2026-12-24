@Test
void aFileNameStaysText() throws IOException {
    String name = "notes\u001b[31m\t2026.txt";
    assertEquals(Screens.expected("untrusted/file-name.txt"),
            Screens.draw(30, 1, screen ->
                    screen.putString(0, 0, name, Style.DEFAULT)));
    assertEquals("notes\uFFFD[31m\uFFFD2026.txt",
            PlainText.clean(name, 60));
}

static void drawPrompt(ScreenBuffer screen, int row,
        String typed, Style style) {
    int end = screen.putString(0, row, "> " + typed, style);
    if (end < screen.width() && row >= 0 && row < screen.height()) {
        screen.setCursor(new Position(end, row));
    }
}

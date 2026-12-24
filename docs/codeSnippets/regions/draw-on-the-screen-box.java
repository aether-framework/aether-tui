final class Box {

    private Box() {
    }

    /** Draws a border; the space inside it is not changed. */
    static void draw(ScreenBuffer screen, int x, int y,
            int width, int height, Style style) {
        if (width < 2 || height < 2) {
            return;
        }
        int right = x + width - 1;
        int bottom = y + height - 1;
        String line = "─".repeat(width - 2);
        screen.putString(x, y, "┌" + line + "┐", style);
        screen.putString(x, bottom, "└" + line + "┘", style);
        Cell side = new Cell("│", style);
        screen.fill(x, y + 1, 1, height - 2, side);
        screen.fill(right, y + 1, 1, height - 2, side);
    }
}

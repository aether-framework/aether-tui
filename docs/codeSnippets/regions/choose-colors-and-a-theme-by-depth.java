static Theme themeFor(ColorDepth depth, boolean light) {
    return switch (depth) {
        case TRUE_COLOR -> light ? Theme.light() : Theme.dark();
        case INDEXED_256 -> light
                ? indexed(231, 236, 26, 124, 28)
                : indexed(234, 253, 75, 168, 114);
        case BASIC_16 -> new Theme(Color.DEFAULT, Color.DEFAULT,
                Color.indexed(4), Color.indexed(1), Color.indexed(2));
        case NONE -> new Theme(Color.DEFAULT, Color.DEFAULT,
                Color.DEFAULT, Color.DEFAULT, Color.DEFAULT);
    };
}

private static Theme indexed(int background, int foreground,
        int accent, int error, int success) {
    return new Theme(
            Color.indexed(background), Color.indexed(foreground),
            Color.indexed(accent), Color.indexed(error),
            Color.indexed(success));
}

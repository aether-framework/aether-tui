static boolean confirm(Terminal terminal) throws IOException {
    byte[] buffer = new byte[64];
    try (RawModeHandle _ = terminal.enterRawMode()) {
        while (true) {
            int count = terminal.channel()
                    .read(buffer, 0, buffer.length, Duration.ofSeconds(1));
            if (count < 0) {
                return false;
            }
            char key = count == 1 ? (char) buffer[0] : ' ';
            if (key == 'y' || key == 'Y') {
                return true;
            }
            if (key == 'n' || key == 'N' || key == '\u0003') {
                return false;
            }
        }
    }
}

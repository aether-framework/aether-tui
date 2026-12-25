package de.splatgames.aether.tui.examples.docs.rawkeys;

import de.splatgames.aether.tui.input.InputDecoder;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.terminal.RawByteChannel;
import de.splatgames.aether.tui.terminal.RawModeHandle;
import de.splatgames.aether.tui.terminal.Terminal;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;

public final class ShowKeys {

    private ShowKeys() {
    }

    // @start region="read-single-keys-decoder"
    static void showKeys(Terminal terminal) throws IOException {
        InputDecoder decoder = new InputDecoder();
        RawByteChannel channel = terminal.channel();
        byte[] buffer = new byte[1024];
        try (RawModeHandle _ = terminal.enterRawMode()) {
            while (true) {
                Duration wait = decoder.timeUntilTimeout()
                        .orElse(Duration.ofSeconds(1));
                int count = channel.read(buffer, 0, buffer.length, wait);
                if (count < 0) {
                    return;
                }
                List<InputEvent> events = count > 0
                        ? decoder.feed(buffer, 0, count)
                        : decoder.checkTimeout();
                for (InputEvent event : events) {
                    if (event instanceof KeyEvent.CharKey(int key, Modifiers modifiers)
                            && (key == 'q' || (key == 'c' && modifiers.control()))) {
                        return;
                    }
                    byte[] line = (name(event) + "\r\n")
                            .getBytes(StandardCharsets.UTF_8);
                    channel.write(line, 0, line.length);
                }
            }
        }
    }

    private static String name(InputEvent event) {
        return switch (event) {
            case KeyEvent.SpecialKey(KeyEvent.SpecialKeyType type, _) -> type.name();
            case KeyEvent.CharKey(int key, _) -> "character " + key;
            default -> "other input";
        };
    }
    // @end

    public static void main(String[] args) throws IOException {
        try (Terminal terminal = Terminal.open()) {
            showKeys(terminal);
        }
    }
}

package de.splatgames.aether.tui.examples.docs.rawkeys;

import de.splatgames.aether.tui.terminal.RawModeHandle;
import de.splatgames.aether.tui.terminal.Terminal;

import java.io.IOException;
import java.time.Duration;

public final class Confirm {

    private Confirm() {
    }

    // @start region="read-single-keys-confirm"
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
    // @end

    // @start region="read-single-keys-main"
    public static void main(String[] args) throws IOException {
        System.out.print("Delete all finished tasks? y / n ");
        System.out.flush();
        try (Terminal terminal = Terminal.open()) {
            System.out.println(confirm(terminal) ? "yes" : "no");
        }
    }
    // @end
}

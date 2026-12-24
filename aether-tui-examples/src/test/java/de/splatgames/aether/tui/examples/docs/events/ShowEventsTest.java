package de.splatgames.aether.tui.examples.docs.events;

import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.input.InputDecoder;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ShowEventsTest {

    @Test
    void showsWhatArrives() throws IOException {
        try (ProgramRun run = ProgramRun.start(new ShowEvents(), 40, 9)) {
            run.type("A\t\u001b[1;5D\u001bx\u001b[<0;5;2M");
            run.type("\u001b[200~Buy milk\u001b[201~");
            assertEquals(Screens.expected("events/events.txt"), run.await("PasteEvent"));
            run.type("\u0003");
            run.awaitEnd();
        }
    }

    @Test
    void aLoneEscapeArrivesAfterTheWait() {
        try (ProgramRun run = ProgramRun.start(new ShowEvents(), 40, 9)) {
            run.type("\u001b");
            run.await("SpecialKey ESCAPE");
        }
    }

    /** The rows of the key tables: what a terminal sends, and what the decoder makes of it. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            a             | CharKey a
            A             | CharKey A
            01            | CharKey a CONTROL
            09            | TAB
            0D            | ENTER
            0A            | CharKey j CONTROL
            08            | BACKSPACE CONTROL
            7F            | BACKSPACE
            00            | CharKey SPACE CONTROL
            1C            | CharKey \\ CONTROL
            1D            | CharKey ] CONTROL
            1E            | CharKey ^ CONTROL
            1F            | CharKey _ CONTROL
            1B x          | CharKey x ALT
            1B X          | CharKey X ALT
            1B 01         | CharKey a CONTROL ALT
            1B 09         | TAB ALT
            1B 0D         | ENTER ALT
            1B 7F         | BACKSPACE ALT
            1B 1B [ A     | UP ALT
            1B [ Z        | TAB SHIFT
            1B [ 1 ; 5 D  | LEFT CONTROL
            1B [ 1 ; 6 D  | LEFT CONTROL SHIFT
            1B [ 5 ; 5 ~  | PAGE_UP CONTROL
            1B O P        | F1
            1B [ 1 5 ~    | F5
            1B [ 1 5 ; 2 ~ | F5 SHIFT
            1B [ 3 4 ~    | F20
            1B [ 3 5 ~    | nothing
            1B [ I        | nothing
            1B [ 1 3 ; 2 u | nothing
            1B [ 2 7 ; 2 ; 1 3 ~ | nothing
            1B [ < 1 2 8 ; 1 ; 1 M | nothing
            """)
    void decodes(String bytes, String expected) {
        assertEquals(expected, decode(bytes));
    }

    @Test
    void anEmojiOfSeveralCodePointsArrivesAsSeveralKeys() {
        String family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67";
        List<InputEvent> events = feed(family.getBytes(StandardCharsets.UTF_8));
        assertEquals(5, events.size());
        assertEquals(1, feed("\uD83D\uDE00".getBytes(StandardCharsets.UTF_8)).size());
    }

    @Test
    void aKeyMatchesOnlyWithItsModifiers() {
        assertTrue(Keys.isQuit(new KeyEvent.CharKey('q', Modifiers.NONE)));
        assertFalse(Keys.isQuit(new KeyEvent.CharKey('q', Modifiers.CONTROL)));
        assertFalse(Keys.isQuit(new KeyEvent.CharKey('q', Modifiers.ALT)));
        assertTrue(Keys.isQuit(new KeyEvent.CharKey('c', Modifiers.CONTROL)));
        assertFalse(Keys.isQuit(new KeyEvent.CharKey('c', Modifiers.NONE)));
    }

    private static List<InputEvent> feed(byte[] bytes) {
        return new InputDecoder(Duration.ofMinutes(1), System::nanoTime).feed(bytes, 0, bytes.length);
    }

    private static String decode(String symbols) {
        String[] parts = symbols.trim().split(" +", -1);
        byte[] bytes = new byte[parts.length];
        for (int i = 0; i < parts.length; i++) {
            bytes[i] = (byte) (parts[i].length() == 2
                    ? Integer.parseInt(parts[i], 16) : parts[i].charAt(0));
        }
        List<String> names = new ArrayList<>();
        for (InputEvent event : feed(bytes)) {
            names.add(switch (event) {
                case KeyEvent.CharKey(int key, Modifiers modifiers) -> "CharKey "
                        + (key == ' ' ? "SPACE" : Character.toString(key)) + names(modifiers);
                case KeyEvent.SpecialKey(KeyEvent.SpecialKeyType key, Modifiers modifiers) -> key + names(modifiers);
                case KeyEvent.FunctionKey(int number, Modifiers modifiers) -> "F" + number + names(modifiers);
                default -> event.toString();
            });
        }
        return names.isEmpty() ? "nothing" : names.stream().collect(Collectors.joining(", "));
    }

    private static String names(Modifiers modifiers) {
        return (modifiers.control() ? " CONTROL" : "") + (modifiers.alt() ? " ALT" : "")
                + (modifiers.shift() ? " SHIFT" : "");
    }
}

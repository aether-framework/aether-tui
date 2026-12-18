package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DispatchResultTest {

    @NotNull
    private static String describe(@NotNull final DispatchResult result) {
        return switch (result) {
            case DispatchResult.Consumed(Cmd command) -> "consumed " + command;
            case DispatchResult.Ignored ignored -> "ignored";
        };
    }

    @Test
    void consumedWithoutCommandCarriesNone() {
        DispatchResult result = DispatchResult.consumed();
        DispatchResult.Consumed consumed = assertInstanceOf(DispatchResult.Consumed.class, result);
        assertSame(Cmd.none(), consumed.command());
        assertTrue(result.isConsumed());
    }

    @Test
    void consumedKeepsCommand() {
        Cmd quit = Cmd.quit();
        DispatchResult result = DispatchResult.consumed(quit);
        assertSame(quit, assertInstanceOf(DispatchResult.Consumed.class, result).command());
        assertTrue(result.isConsumed());
        assertNotSame(DispatchResult.consumed(quit), DispatchResult.consumed(quit));
        assertEquals(DispatchResult.consumed(quit), DispatchResult.consumed(quit));
    }

    @Test
    void consumedRejectsNull() {
        NullPointerException e = assertThrows(NullPointerException.class, () -> DispatchResult.consumed(null));
        assertEquals("command", e.getMessage());
        NullPointerException direct = assertThrows(NullPointerException.class,
                () -> new DispatchResult.Consumed(null));
        assertEquals("command", direct.getMessage());
    }

    @Test
    void ignoredIsNotConsumed() {
        assertFalse(DispatchResult.ignored().isConsumed());
        assertFalse(new DispatchResult.Ignored().isConsumed());
        assertInstanceOf(DispatchResult.Ignored.class, DispatchResult.ignored());
    }

    @Test
    void sharedInstances() {
        assertSame(DispatchResult.consumed(), DispatchResult.consumed());
        assertSame(DispatchResult.ignored(), DispatchResult.ignored());
        assertEquals(new DispatchResult.Ignored(), DispatchResult.ignored());
        assertEquals(new DispatchResult.Consumed(Cmd.none()), DispatchResult.consumed());
    }

    @Test
    void exhaustiveSwitchCompiles() {
        assertEquals("ignored", describe(DispatchResult.ignored()));
        assertEquals("consumed Quit[]", describe(DispatchResult.consumed(Cmd.quit())));
    }
}

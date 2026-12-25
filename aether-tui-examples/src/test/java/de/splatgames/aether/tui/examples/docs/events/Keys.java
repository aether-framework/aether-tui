package de.splatgames.aether.tui.examples.docs.events;

import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;

/** Tells keys apart that differ only in their modifiers. */
final class Keys {

    private Keys() {
    }

    // @start region="which-keys-arrive-check-modifiers"
    static boolean isQuit(KeyEvent event) {
        if (!(event instanceof KeyEvent.CharKey(int key, Modifiers modifiers))) {
            return false;
        }
        return (key == 'q' && modifiers.isNone())
                || (key == 'c' && modifiers.equals(Modifiers.CONTROL));
    }
    // @end
}

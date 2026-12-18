package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KeymapTest {

    @NotNull
    private static final KeyEvent CTRL_S = new KeyEvent.CharKey('s', Modifiers.CONTROL);
    @NotNull
    private static final KeyEvent CTRL_O = new KeyEvent.CharKey('o', Modifiers.CONTROL);
    @NotNull
    private static final KeyEvent PLAIN_S = new KeyEvent.CharKey('s', Modifiers.NONE);
    @NotNull
    private static final KeyEvent F1 = new KeyEvent.FunctionKey(1, Modifiers.NONE);

    private interface Action extends Runnable {
    }

    @Test
    void bindAndFind() {
        Keymap<String> keymap = new Keymap<>();
        keymap.bind(CTRL_S, "save", "save-action");
        Optional<KeyBinding<String>> found =
                keymap.find(new KeyEvent.CharKey('s', new Modifiers(false, false, true, false)));
        assertTrue(found.isPresent());
        assertEquals(new KeyBinding<>(CTRL_S, "save", "save-action"), found.get());
        assertTrue(keymap.find(CTRL_O).isEmpty());
        assertEquals(1, keymap.size());
        assertFalse(keymap.isEmpty());
    }

    @Test
    void bindReturnsThis() {
        Keymap<String> keymap = new Keymap<>();
        assertSame(keymap, keymap.bind(CTRL_S, "save", "s"));
        assertSame(keymap, keymap.bind(new KeyBinding<>(CTRL_O, "open", "o")));
    }

    @Test
    void duplicateTriggerThrowsAndKeepsFirst() {
        Keymap<String> keymap = new Keymap<String>().bind(CTRL_S, "save", "first");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> keymap.bind(CTRL_S, "save again", "second"));
        assertEquals("already bound: " + CTRL_S, e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> keymap.bind(new KeyBinding<>(CTRL_S, "x", "third")));
        assertEquals(Optional.of("first"), keymap.actionFor(CTRL_S));
        assertEquals(1, keymap.size());
    }

    @Test
    void unbindRemoves() {
        Keymap<String> keymap = new Keymap<String>().bind(CTRL_S, "save", "s").bind(CTRL_O, "open", "o");
        assertTrue(keymap.unbind(CTRL_S));
        assertTrue(keymap.find(CTRL_S).isEmpty());
        assertEquals(1, keymap.size());
        assertTrue(keymap.unbind(CTRL_O));
        assertTrue(keymap.isEmpty());
    }

    @Test
    void unbindAbsentReturnsFalse() {
        Keymap<String> keymap = new Keymap<String>().bind(CTRL_S, "save", "s");
        assertFalse(keymap.unbind(PLAIN_S));
        assertFalse(new Keymap<String>().unbind(CTRL_S));
        assertEquals(1, keymap.size());
    }

    @Test
    void rebindMovesToEnd() {
        Keymap<String> keymap = new Keymap<String>().bind(CTRL_S, "save", "s").bind(CTRL_O, "open", "o");
        keymap.unbind(CTRL_S);
        keymap.bind(CTRL_S, "save as", "s2");
        assertEquals(List.of(new KeyBinding<>(CTRL_O, "open", "o"), new KeyBinding<>(CTRL_S, "save as", "s2")),
                keymap.bindings());
    }

    @Test
    void exactModifierMatch() {
        Keymap<String> keymap = new Keymap<String>().bind(CTRL_S, "save", "s");
        assertTrue(keymap.find(PLAIN_S).isEmpty());
        assertTrue(keymap.find(new KeyEvent.CharKey('s', Modifiers.ALT)).isEmpty());
        assertTrue(keymap.find(new KeyEvent.CharKey('s', new Modifiers(false, true, true, false))).isEmpty());
        Keymap<String> tabs = new Keymap<String>()
                .bind(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, Modifiers.SHIFT), "back", "b");
        assertTrue(tabs.find(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, Modifiers.NONE)).isEmpty());
    }

    @Test
    void bindingsInBindOrderAndUnmodifiable() {
        Keymap<String> keymap = new Keymap<String>().bind(F1, "help", "h").bind(CTRL_S, "save", "s")
                .bind(CTRL_O, "", "o");
        List<KeyBinding<String>> bindings = keymap.bindings();
        assertEquals(List.of(new KeyBinding<>(F1, "help", "h"), new KeyBinding<>(CTRL_S, "save", "s"),
                new KeyBinding<>(CTRL_O, "", "o")), bindings);
        assertThrows(UnsupportedOperationException.class, () -> bindings.add(new KeyBinding<>(PLAIN_S, "x", "x")));
        assertThrows(UnsupportedOperationException.class, () -> bindings.remove(0));
        assertTrue(new Keymap<String>().bindings().isEmpty());
    }

    @Test
    void bindingsSnapshotIndependentOfLaterBinds() {
        Keymap<String> keymap = new Keymap<String>().bind(CTRL_S, "save", "s");
        List<KeyBinding<String>> before = keymap.bindings();
        keymap.bind(CTRL_O, "open", "o");
        keymap.unbind(CTRL_S);
        assertEquals(List.of(new KeyBinding<>(CTRL_S, "save", "s")), before);
    }

    @Test
    void actionForReturnsAction() {
        Keymap<String> keymap = new Keymap<String>().bind(CTRL_S, "save", "save-msg");
        assertEquals(Optional.of("save-msg"), keymap.actionFor(CTRL_S));
        assertEquals(Optional.empty(), keymap.actionFor(CTRL_O));
    }

    @Test
    void dispatchRunsSupplierOnce() {
        AtomicInteger calls = new AtomicInteger();
        Cmd command = Cmd.mouseMode(MouseMode.DRAG);
        Keymap<Supplier<Cmd>> keymap = new Keymap<Supplier<Cmd>>().bind(CTRL_S, "save", () -> {
            calls.incrementAndGet();
            return command;
        });
        DispatchResult result = Keymap.dispatch(keymap, CTRL_S);
        assertEquals(1, calls.get());
        assertEquals(new DispatchResult.Consumed(command), result);
        assertSame(command, ((DispatchResult.Consumed) result).command());
    }

    @Test
    void dispatchUnboundIsIgnored() {
        AtomicInteger calls = new AtomicInteger();
        Keymap<Supplier<Cmd>> keymap = new Keymap<Supplier<Cmd>>().bind(CTRL_S, "save", () -> {
            calls.incrementAndGet();
            return Cmd.none();
        });
        assertSame(DispatchResult.ignored(), Keymap.dispatch(keymap, PLAIN_S));
        assertSame(DispatchResult.ignored(), Keymap.dispatch(new Keymap<Supplier<Cmd>>(), CTRL_S));
        assertEquals(0, calls.get());
    }

    @Test
    void dispatchNullCommandThrows() {
        Keymap<Supplier<Cmd>> keymap = new Keymap<Supplier<Cmd>>().bind(CTRL_S, "save", () -> null);
        NullPointerException e = assertThrows(NullPointerException.class, () -> Keymap.dispatch(keymap, CTRL_S));
        assertEquals("action returned null", e.getMessage());
        IllegalStateException failure = new IllegalStateException("boom");
        Keymap<Supplier<Cmd>> failing = new Keymap<Supplier<Cmd>>().bind(CTRL_O, "open", () -> {
            throw failure;
        });
        assertSame(failure, assertThrows(IllegalStateException.class, () -> Keymap.dispatch(failing, CTRL_O)));
    }

    @Test
    void bindWideningBindingStoresExactType() {
        Action action = () -> { };
        KeyBinding<Action> narrow = new KeyBinding<>(F1, "help", action);
        Keymap<Object> keymap = new Keymap<>();
        keymap.bind(narrow);
        KeyBinding<Object> stored = keymap.find(F1).orElseThrow();
        assertSame(action, stored.action());
        assertEquals(F1, stored.trigger());
        assertEquals("help", stored.description());
        Keymap<Supplier<? extends Cmd>> suppliers = new Keymap<>();
        Supplier<Cmd> quit = Cmd::quit;
        suppliers.bind(new KeyBinding<>(CTRL_S, "quit", quit));
        assertEquals(new DispatchResult.Consumed(Cmd.quit()), Keymap.dispatch(suppliers, CTRL_S));
    }

    @Test
    void nullArgumentsThrow() {
        Keymap<String> keymap = new Keymap<>();
        assertEquals("trigger",
                assertThrows(NullPointerException.class, () -> keymap.bind(null, "d", "a")).getMessage());
        assertEquals("description",
                assertThrows(NullPointerException.class, () -> keymap.bind(CTRL_S, null, "a")).getMessage());
        assertEquals("action",
                assertThrows(NullPointerException.class, () -> keymap.bind(CTRL_S, "d", null)).getMessage());
        assertEquals("binding", assertThrows(NullPointerException.class,
                () -> keymap.bind((KeyBinding<String>) null)).getMessage());
        assertEquals("trigger", assertThrows(NullPointerException.class, () -> keymap.unbind(null)).getMessage());
        assertEquals("key", assertThrows(NullPointerException.class, () -> keymap.find(null)).getMessage());
        assertEquals("key", assertThrows(NullPointerException.class, () -> keymap.actionFor(null)).getMessage());
        assertEquals("keymap",
                assertThrows(NullPointerException.class, () -> Keymap.dispatch(null, CTRL_S)).getMessage());
        assertEquals("key", assertThrows(NullPointerException.class,
                () -> Keymap.dispatch(new Keymap<Supplier<Cmd>>(), null)).getMessage());
        assertTrue(keymap.isEmpty());
    }
}

package de.splatgames.aether.tui.view;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.input.PasteEvent;
import de.splatgames.aether.tui.input.ResizeEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FocusRingTest {

    @NotNull
    private static final KeyEvent TAB = new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, Modifiers.NONE);
    @NotNull
    private static final KeyEvent SHIFT_TAB =
            new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, Modifiers.SHIFT);
    @NotNull
    private static final KeyEvent LETTER = new KeyEvent.CharKey('x', Modifiers.NONE);

    @NotNull
    private final List<String> log = new ArrayList<>();
    @NotNull
    private final FocusRing ring = new FocusRing();

    private record Marker(@NotNull String name) implements Msg {
    }

    /**
     * A focusable that appends "name.callback" to the shared log; each callback can be replaced
     * to return a marker command, return null, throw, or touch the ring.
     */
    private final class Member implements Focusable {
        @NotNull
        private final String name;
        @NotNull
        Function<KeyEvent, DispatchResult> keys = key -> DispatchResult.ignored();
        @NotNull
        Function<PasteEvent, DispatchResult> pastes = paste -> DispatchResult.ignored();
        @NotNull
        Supplier<Cmd> gained = Cmd::none;
        @NotNull
        Supplier<Cmd> lost = Cmd::none;

        Member(@NotNull final String name) {
            this.name = name;
        }

        @Override
        @NotNull
        public DispatchResult handleKey(@NotNull final KeyEvent key) {
            log.add(this.name + ".handleKey");
            return this.keys.apply(key);
        }

        @Override
        @NotNull
        public DispatchResult handlePaste(@NotNull final PasteEvent paste) {
            log.add(this.name + ".handlePaste");
            return this.pastes.apply(paste);
        }

        @Override
        @NotNull
        public Cmd onFocusGained() {
            log.add(this.name + ".gained focused=" + focusedName());
            return this.gained.get();
        }

        @Override
        @NotNull
        public Cmd onFocusLost() {
            log.add(this.name + ".lost focused=" + focusedName());
            return this.lost.get();
        }
    }

    @NotNull
    private String focusedName() {
        return this.ring.focused().map(member -> ((Member) member).name).orElse("none");
    }

    @NotNull
    private static Cmd marker(@NotNull final String name) {
        return Cmd.tick(Duration.ZERO, at -> new Marker(name));
    }

    @Nullable
    private static Cmd nullCmd() {
        return null;
    }

    @NotNull
    private Member member(@NotNull final String name) {
        return new Member(name);
    }

    @NotNull
    private List<Member> fill(@NotNull final String... names) {
        List<Member> members = new ArrayList<>();
        for (String name : names) {
            Member member = member(name);
            Cmd ignored = this.ring.add(member);
            members.add(member);
        }
        this.log.clear();
        return members;
    }

    @Test
    void firstAddFocusesAndReturnsGainedCommand() {
        Member a = member("a");
        Cmd gained = marker("a gained");
        a.gained = () -> gained;
        Cmd result = this.ring.add(a);
        assertSame(gained, result);
        assertEquals(Optional.of(a), this.ring.focused());
        assertEquals(List.of("a.gained focused=a"), this.log);
    }

    @Test
    void laterAddDoesNotChangeFocus() {
        Member a = fill("a").getFirst();
        Member b = member("b");
        b.gained = () -> marker("b");
        assertSame(Cmd.none(), this.ring.add(b));
        assertSame(a, this.ring.focused().orElseThrow());
        assertEquals(List.of(), this.log);
        assertEquals(List.of(a, b), this.ring.members());
    }

    @Test
    void addDuplicateThrows() {
        Member a = fill("a").getFirst();
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> this.ring.add(a));
        assertEquals("already a member", e.getMessage());
        assertEquals(1, this.ring.size());
    }

    @Test
    void focusNextWrapsAround() {
        List<Member> m = fill("a", "b", "c");
        Cmd lostA = marker("lost a");
        Cmd gainedB = marker("gained b");
        m.get(0).lost = () -> lostA;
        m.get(1).gained = () -> gainedB;
        Cmd result = this.ring.focusNext();
        assertEquals(new Cmd.Batch(List.of(lostA, gainedB)), result);
        assertSame(m.get(1), this.ring.focused().orElseThrow());
        Cmd ignored = this.ring.focusNext();
        assertSame(m.get(2), this.ring.focused().orElseThrow());
        ignored = this.ring.focusNext();
        assertSame(m.get(0), this.ring.focused().orElseThrow());
        assertEquals(List.of("a.lost focused=a", "b.gained focused=b", "b.lost focused=b", "c.gained focused=c",
                "c.lost focused=c", "a.gained focused=a"), this.log);
    }

    @Test
    void focusPreviousWrapsAround() {
        List<Member> m = fill("a", "b", "c");
        Cmd ignored = this.ring.focusPrevious();
        assertSame(m.get(2), this.ring.focused().orElseThrow());
        ignored = this.ring.focusPrevious();
        assertSame(m.get(1), this.ring.focused().orElseThrow());
        assertEquals(List.of("a.lost focused=a", "c.gained focused=c", "c.lost focused=c", "b.gained focused=b"),
                this.log);
    }

    @Test
    void singleMemberTraversalRunsNoCallbacks() {
        Member a = fill("a").getFirst();
        a.gained = () -> marker("unexpected");
        assertSame(Cmd.none(), this.ring.focusNext());
        assertSame(Cmd.none(), this.ring.focusPrevious());
        assertEquals(List.of(), this.log);
        assertEquals(new DispatchResult.Consumed(Cmd.none()), this.ring.dispatch(TAB));
        assertEquals(new DispatchResult.Consumed(Cmd.none()), this.ring.dispatch(SHIFT_TAB));
        assertEquals(List.of("a.handleKey", "a.handleKey"), this.log);
        assertSame(a, this.ring.focused().orElseThrow());
    }

    @Test
    void emptyRingOperationsAreNoOps() {
        assertSame(Cmd.none(), this.ring.focusNext());
        assertSame(Cmd.none(), this.ring.focusPrevious());
        assertSame(DispatchResult.ignored(), this.ring.dispatch(TAB));
        assertSame(DispatchResult.ignored(), this.ring.dispatch(LETTER));
        assertSame(DispatchResult.ignored(), this.ring.dispatch(new PasteEvent("text")));
        assertEquals(Optional.empty(), this.ring.focused());
        assertTrue(this.ring.isEmpty());
        assertEquals(0, this.ring.size());
        assertSame(Cmd.none(), this.ring.remove(member("x")));
    }

    @Test
    void focusNonMemberThrows() {
        fill("a");
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> this.ring.focus(member("z")));
        assertEquals("not a member", e.getMessage());
        assertThrows(IllegalArgumentException.class, () -> new FocusRing().focus(member("y")));
    }

    @Test
    void focusAlreadyFocusedRunsNoCallbacks() {
        List<Member> m = fill("a", "b");
        assertSame(Cmd.none(), this.ring.focus(m.get(0)));
        assertEquals(List.of(), this.log);
    }

    @Test
    void focusCallbackOrderAndFocusedDuringCallbacks() {
        List<Member> m = fill("a", "b", "c");
        Cmd lost = marker("lost");
        Cmd gained = marker("gained");
        m.get(0).lost = () -> lost;
        m.get(2).gained = () -> gained;
        Cmd result = this.ring.focus(m.get(2));
        assertEquals(List.of("a.lost focused=a", "c.gained focused=c"), this.log);
        Cmd.Batch batch = (Cmd.Batch) result;
        assertSame(lost, batch.commands().get(0));
        assertSame(gained, batch.commands().get(1));
    }

    @Test
    void removeFocusedMovesToSuccessor() {
        List<Member> m = fill("a", "b", "c");
        Cmd ignored = this.ring.focus(m.get(1));
        this.log.clear();
        Cmd lost = marker("lost b");
        Cmd gained = marker("gained c");
        m.get(1).lost = () -> lost;
        m.get(2).gained = () -> gained;
        Cmd result = this.ring.remove(m.get(1));
        assertEquals(List.of("b.lost focused=b", "c.gained focused=c"), this.log);
        assertEquals(new Cmd.Batch(List.of(lost, gained)), result);
        assertEquals(List.of(m.get(0), m.get(2)), this.ring.members());
        assertSame(m.get(2), this.ring.focused().orElseThrow());
    }

    @Test
    void removeFocusedLastWrapsToFirst() {
        List<Member> m = fill("a", "b", "c");
        Cmd ignored = this.ring.focus(m.get(2));
        this.log.clear();
        ignored = this.ring.remove(m.get(2));
        assertEquals(List.of("c.lost focused=c", "a.gained focused=a"), this.log);
        assertSame(m.get(0), this.ring.focused().orElseThrow());
        assertFalse(this.ring.contains(m.get(2)));
    }

    @Test
    void removeBeforeFocusedKeepsFocus() {
        List<Member> m = fill("a", "b", "c");
        Cmd ignored = this.ring.focus(m.get(2));
        this.log.clear();
        assertSame(Cmd.none(), this.ring.remove(m.get(0)));
        assertEquals(List.of(), this.log);
        assertSame(m.get(2), this.ring.focused().orElseThrow());
        ignored = this.ring.focusPrevious();
        assertSame(m.get(1), this.ring.focused().orElseThrow());
    }

    @Test
    void removeAfterFocusedKeepsFocus() {
        List<Member> m = fill("a", "b", "c");
        assertSame(Cmd.none(), this.ring.remove(m.get(2)));
        assertEquals(List.of(), this.log);
        assertSame(m.get(0), this.ring.focused().orElseThrow());
        assertEquals(2, this.ring.size());
    }

    @Test
    void removeOnlyMemberEmptiesRing() {
        Member a = fill("a").getFirst();
        Cmd lost = marker("lost");
        a.lost = () -> lost;
        assertSame(lost, this.ring.remove(a));
        assertEquals(List.of("a.lost focused=a"), this.log);
        assertTrue(this.ring.isEmpty());
        assertEquals(Optional.empty(), this.ring.focused());
        Member b = member("b");
        Cmd ignored = this.ring.add(b);
        assertSame(b, this.ring.focused().orElseThrow());
    }

    @Test
    void removeAbsentReturnsNone() {
        List<Member> m = fill("a", "b");
        assertSame(Cmd.none(), this.ring.remove(member("z")));
        assertEquals(List.of(m.get(0), m.get(1)), this.ring.members());
        assertEquals(List.of(), this.log);
    }

    @Test
    void mutationFromFocusCallbackThrows() {
        List<Member> m = fill("a", "b");
        List<RuntimeException> failures = new ArrayList<>();
        m.get(0).lost = () -> {
            try {
                Cmd ignored = this.ring.remove(m.get(0));
            } catch (IllegalStateException e) {
                failures.add(e);
            }
            try {
                Cmd ignored = this.ring.add(member("c"));
            } catch (IllegalStateException e) {
                failures.add(e);
            }
            try {
                Cmd ignored = this.ring.focusNext();
            } catch (IllegalStateException e) {
                failures.add(e);
            }
            try {
                Cmd ignored = this.ring.focusPrevious();
            } catch (IllegalStateException e) {
                failures.add(e);
            }
            try {
                Cmd ignored = this.ring.focus(m.get(1));
            } catch (IllegalStateException e) {
                failures.add(e);
            }
            return Cmd.none();
        };
        Cmd ignored = this.ring.focusNext();
        assertEquals(5, failures.size());
        for (RuntimeException failure : failures) {
            assertEquals("the focus ring must not change while notifying a member", failure.getMessage());
        }
        assertEquals(List.of(m.get(0), m.get(1)), this.ring.members());
        assertSame(m.get(1), this.ring.focused().orElseThrow());

        m.get(0).gained = () -> this.ring.remove(m.get(1));
        IllegalStateException e = assertThrows(IllegalStateException.class, this.ring::focusNext);
        assertEquals("the focus ring must not change while notifying a member", e.getMessage());
        assertSame(m.get(0), this.ring.focused().orElseThrow());
        assertEquals(2, this.ring.size());
    }

    @Test
    void throwingLostLeavesFocusUnchanged() {
        List<Member> m = fill("a", "b");
        m.get(0).lost = () -> {
            throw new IllegalStateException("lost failed");
        };
        assertEquals("lost failed", assertThrows(IllegalStateException.class,
                () -> this.ring.focus(m.get(1))).getMessage());
        assertSame(m.get(0), this.ring.focused().orElseThrow());
        assertThrows(IllegalStateException.class, () -> this.ring.remove(m.get(0)));
        assertEquals(List.of(m.get(0), m.get(1)), this.ring.members());
        assertSame(m.get(0), this.ring.focused().orElseThrow());
    }

    @Test
    void throwingGainedLeavesNewFocusAndResetsGuard() {
        List<Member> m = fill("a", "b");
        m.get(1).gained = () -> {
            throw new IllegalArgumentException("gained failed");
        };
        assertEquals("gained failed",
                assertThrows(IllegalArgumentException.class, () -> this.ring.focus(m.get(1))).getMessage());
        assertSame(m.get(1), this.ring.focused().orElseThrow());
        this.log.clear();
        Cmd ignored = this.ring.focus(m.get(0));
        assertSame(m.get(0), this.ring.focused().orElseThrow());
        assertEquals(List.of("b.lost focused=b", "a.gained focused=a"), this.log);
    }

    @Test
    void dispatchKeyToFocused() {
        List<Member> m = fill("a", "b");
        List<KeyEvent> received = new ArrayList<>();
        Cmd command = marker("typed");
        m.get(0).keys = key -> {
            received.add(key);
            return DispatchResult.consumed(command);
        };
        DispatchResult result = this.ring.dispatch(LETTER);
        assertEquals(new DispatchResult.Consumed(command), result);
        assertEquals(List.of(LETTER), received);
        assertEquals(List.of("a.handleKey"), this.log);
        m.get(0).keys = key -> DispatchResult.ignored();
        assertSame(DispatchResult.ignored(), this.ring.dispatch(LETTER));
    }

    @Test
    void consumedKeySkipsTraversal() {
        List<Member> m = fill("a", "b");
        m.get(0).keys = key -> DispatchResult.consumed();
        assertSame(DispatchResult.consumed(), this.ring.dispatch(TAB));
        assertSame(m.get(0), this.ring.focused().orElseThrow());
        assertEquals(List.of("a.handleKey"), this.log);
    }

    @Test
    void ignoredTabFocusesNext() {
        List<Member> m = fill("a", "b", "c");
        Cmd gained = marker("gained b");
        m.get(1).gained = () -> gained;
        DispatchResult result = this.ring.dispatch(TAB);
        assertEquals(new DispatchResult.Consumed(gained), result);
        assertSame(m.get(1), this.ring.focused().orElseThrow());
        assertEquals(List.of("a.handleKey", "a.lost focused=a", "b.gained focused=b"), this.log);
    }

    @Test
    void ignoredShiftTabFocusesPrevious() {
        List<Member> m = fill("a", "b", "c");
        DispatchResult result = this.ring.dispatch(SHIFT_TAB);
        assertEquals(new DispatchResult.Consumed(Cmd.none()), result);
        assertSame(m.get(2), this.ring.focused().orElseThrow());
        assertEquals(List.of("a.handleKey", "a.lost focused=a", "c.gained focused=c"), this.log);
    }

    @Test
    void controlTabIsNotTraversal() {
        List<Member> m = fill("a", "b");
        KeyEvent controlTab = new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, Modifiers.CONTROL);
        KeyEvent altShiftTab =
                new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.TAB, new Modifiers(true, true, false, false));
        assertSame(DispatchResult.ignored(), this.ring.dispatch(controlTab));
        assertSame(DispatchResult.ignored(), this.ring.dispatch(altShiftTab));
        assertSame(DispatchResult.ignored(), this.ring.dispatch(new KeyEvent.CharKey('i', Modifiers.CONTROL)));
        assertSame(m.get(0), this.ring.focused().orElseThrow());
    }

    @Test
    void dispatchPasteToFocused() {
        List<Member> m = fill("a", "b");
        PasteEvent paste = new PasteEvent("hello");
        List<PasteEvent> received = new ArrayList<>();
        m.get(1).pastes = event -> {
            received.add(event);
            return DispatchResult.consumed();
        };
        assertSame(DispatchResult.ignored(), this.ring.dispatch(paste));
        Cmd ignored = this.ring.focusNext();
        this.log.clear();
        assertSame(DispatchResult.consumed(), this.ring.dispatch(paste));
        assertEquals(List.of(paste), received);
        assertEquals(List.of("b.handlePaste"), this.log);
    }

    @Test
    void defaultFocusableIgnoresPasteAndHasNoFocusCommands() {
        Focusable plain = key -> DispatchResult.consumed();
        assertSame(DispatchResult.ignored(), plain.handlePaste(new PasteEvent("x")));
        assertSame(Cmd.none(), plain.onFocusGained());
        assertSame(Cmd.none(), plain.onFocusLost());
        assertSame(Cmd.none(), this.ring.add(plain));
        assertSame(DispatchResult.ignored(), this.ring.dispatch(new PasteEvent("x")));
    }

    @Test
    void mouseAndResizeAreIgnored() {
        fill("a", "b");
        InputEvent mouse = new MouseEvent(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, 0, 0, Modifiers.NONE);
        assertSame(DispatchResult.ignored(), this.ring.dispatch(mouse));
        assertSame(DispatchResult.ignored(), this.ring.dispatch(new ResizeEvent(80, 24)));
        assertEquals(List.of(), this.log);
    }

    @Test
    void handlerMayMoveFocus() {
        List<Member> m = fill("a", "b", "c");
        m.get(0).keys = key -> {
            Cmd ignored = this.ring.focus(m.get(2));
            return DispatchResult.consumed();
        };
        assertSame(DispatchResult.consumed(), this.ring.dispatch(TAB));
        assertSame(m.get(2), this.ring.focused().orElseThrow());
        assertEquals(List.of("a.handleKey", "a.lost focused=a", "c.gained focused=c"), this.log);

        this.log.clear();
        m.get(2).keys = key -> {
            Cmd ignored = this.ring.focus(m.get(1));
            return DispatchResult.ignored();
        };
        assertEquals(new DispatchResult.Consumed(Cmd.none()), this.ring.dispatch(TAB));
        assertSame(m.get(2), this.ring.focused().orElseThrow());
        assertEquals(List.of("c.handleKey", "c.lost focused=c", "b.gained focused=b", "b.lost focused=b",
                "c.gained focused=c"), this.log);

        this.log.clear();
        m.get(2).keys = key -> {
            Cmd ignored = this.ring.remove(m.get(2));
            return DispatchResult.ignored();
        };
        assertEquals(new DispatchResult.Consumed(Cmd.none()), this.ring.dispatch(TAB));
        assertEquals(List.of(m.get(0), m.get(1)), this.ring.members());
        assertSame(m.get(1), this.ring.focused().orElseThrow());
    }

    @Test
    void identityMembership() {
        record Button(@NotNull String label) implements Focusable {
            @Override
            @NotNull
            public DispatchResult handleKey(@NotNull final KeyEvent key) {
                return DispatchResult.ignored();
            }
        }
        Button first = new Button("ok");
        Button second = new Button("ok");
        assertEquals(first, second);
        Cmd ignored = this.ring.add(first);
        assertFalse(this.ring.contains(second));
        ignored = this.ring.add(second);
        assertEquals(2, this.ring.size());
        assertThrows(IllegalArgumentException.class, () -> this.ring.add(first));
        ignored = this.ring.remove(second);
        assertTrue(this.ring.contains(first));
        assertFalse(this.ring.contains(second));
        assertSame(first, this.ring.focused().orElseThrow());
    }

    @Test
    void membersSnapshotIsUnmodifiable() {
        List<Member> m = fill("a", "b");
        List<Focusable> members = this.ring.members();
        assertThrows(UnsupportedOperationException.class, () -> members.add(member("c")));
        assertThrows(UnsupportedOperationException.class, members::clear);
        Cmd ignored = this.ring.remove(m.get(1));
        assertEquals(List.of(m.get(0), m.get(1)), members);
    }

    @Test
    void nullResultsThrow() {
        List<Member> m = fill("a", "b");
        m.get(0).keys = key -> null;
        assertEquals("handleKey returned null",
                assertThrows(NullPointerException.class, () -> this.ring.dispatch(LETTER)).getMessage());
        m.get(0).pastes = paste -> null;
        assertEquals("handlePaste returned null",
                assertThrows(NullPointerException.class, () -> this.ring.dispatch(new PasteEvent("p"))).getMessage());
        m.get(0).lost = FocusRingTest::nullCmd;
        assertEquals("onFocusLost returned null",
                assertThrows(NullPointerException.class, this.ring::focusNext).getMessage());
        m.get(0).lost = Cmd::none;
        m.get(1).gained = FocusRingTest::nullCmd;
        assertEquals("onFocusGained returned null",
                assertThrows(NullPointerException.class, this.ring::focusNext).getMessage());
        Member c = member("c");
        c.gained = FocusRingTest::nullCmd;
        assertEquals("onFocusGained returned null",
                assertThrows(NullPointerException.class, () -> new FocusRing().add(c)).getMessage());
    }

    @Test
    void nullArgumentsThrow() {
        assertEquals("member", assertThrows(NullPointerException.class, () -> this.ring.add(null)).getMessage());
        assertEquals("member", assertThrows(NullPointerException.class, () -> this.ring.remove(null)).getMessage());
        assertEquals("member", assertThrows(NullPointerException.class, () -> this.ring.focus(null)).getMessage());
        assertEquals("member", assertThrows(NullPointerException.class, () -> this.ring.contains(null)).getMessage());
        assertEquals("event", assertThrows(NullPointerException.class, () -> this.ring.dispatch(null)).getMessage());
    }
}

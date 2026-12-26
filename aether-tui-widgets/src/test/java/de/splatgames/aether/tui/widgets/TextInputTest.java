package de.splatgames.aether.tui.widgets;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.PasteEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Position;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Region;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers editing, key handling, listeners, paste and rendering of {@link TextInput}. Non-ASCII text
 * is built from code points so that every test input is visible in the source.
 */
class TextInputTest {

    private static final int ACUTE = 0x0301;
    private static final int ZWJ = 0x200D;
    private static final int ZWSP = 0x200B;
    private static final int HAN = 0x6F22;
    private static final int ZI = 0x5B57;
    private static final int WEN = 0x6587;
    private static final int GRINNING = 0x1F600;

    @NotNull
    private static final Theme THEME = Theme.dark();
    @NotNull
    private static final Style BASE = THEME.baseStyle();

    @NotNull
    private static String str(@NotNull final int... codePoints) {
        StringBuilder builder = new StringBuilder();
        for (int codePoint : codePoints) {
            builder.appendCodePoint(codePoint);
        }
        return builder.toString();
    }

    @NotNull
    private static KeyEvent character(final int codePoint) {
        return new KeyEvent.CharKey(codePoint, Modifiers.NONE);
    }

    @NotNull
    private static KeyEvent ctrl(final char letter) {
        return new KeyEvent.CharKey(letter, Modifiers.CONTROL);
    }

    @NotNull
    private static KeyEvent special(@NotNull final KeyEvent.SpecialKeyType type) {
        return new KeyEvent.SpecialKey(type, Modifiers.NONE);
    }

    @NotNull
    private static KeyEvent special(@NotNull final KeyEvent.SpecialKeyType type, @NotNull final Modifiers modifiers) {
        return new KeyEvent.SpecialKey(type, modifiers);
    }

    private static void type(@NotNull final TextInput input, @NotNull final String text) {
        text.codePoints().forEach(codePoint -> assertTrue(input.handleKey(character(codePoint)).isConsumed()));
    }

    @NotNull
    private static TextInput withText(@NotNull final String text) {
        TextInput input = new TextInput();
        input.setText(text);
        return input;
    }

    @NotNull
    private static ScreenBuffer filled(final int width, final int height) {
        ScreenBuffer screen = new ScreenBuffer(width, height);
        screen.fill(0, 0, width, height, new Cell("z", Style.DEFAULT));
        return screen;
    }

    // Concatenates the symbols of a row segment; a continuation cell contributes nothing, so a wide
    // character reads as itself.
    @NotNull
    private static String row(@NotNull final ScreenBuffer screen, final int y, final int from, final int to) {
        StringBuilder builder = new StringBuilder();
        for (int x = from; x < to; x++) {
            builder.append(screen.get(x, y).symbol());
        }
        return builder.toString();
    }

    @NotNull
    private static Optional<Position> at(final int x, final int y) {
        return Optional.of(new Position(x, y));
    }

    @NotNull
    private static ScreenBuffer renderFocused(@NotNull final TextInput input, final int width) {
        Cmd ignored = input.onFocusGained();
        ScreenBuffer screen = new ScreenBuffer(10, 1);
        input.render(screen, new Region(0, 0, width, 1), THEME);
        return screen;
    }

    // State

    @Test
    void newInputIsEmptyUnfocusedWithCursorZero() {
        TextInput input = new TextInput();
        assertEquals("", input.text());
        assertEquals(0, input.cursor());
        assertEquals("", input.placeholder());
        assertFalse(input.isFocused());
        assertSame(DispatchResult.ignored(), input.handleKey(special(KeyEvent.SpecialKeyType.ENTER)));
    }

    @Test
    void setTextSanitizesAndMovesCursorToEnd() {
        TextInput input = new TextInput();
        input.setText("a\nb");
        assertEquals("a b", input.text());
        assertEquals(3, input.cursor());
        input.setText("x\033[1m\r\ny");
        assertEquals("x[1m y", input.text());
        assertEquals(6, input.cursor());
        input.setText("");
        assertEquals(0, input.cursor());
    }

    @Test
    void setTextDoesNotCallChangeListener() {
        AtomicInteger calls = new AtomicInteger();
        TextInput input = new TextInput().onChange(text -> {
            calls.incrementAndGet();
            return Cmd.none();
        });
        input.setText("abc");
        input.setCursor(1);
        input.setPlaceholder("hint");
        assertEquals(0, calls.get());
    }

    @Test
    void setTextRejectsNull() {
        TextInput input = withText("keep");
        NullPointerException e = assertThrows(NullPointerException.class, () -> input.setText(null));
        assertEquals("text", e.getMessage());
        assertEquals("keep", input.text());
    }

    @Test
    void setCursorAcceptsLength() {
        TextInput input = withText("abc");
        input.setCursor(0);
        assertEquals(0, input.cursor());
        input.setCursor(3);
        assertEquals(3, input.cursor());
        input.setCursor(2);
        assertEquals(2, input.cursor());
    }

    @Test
    void setCursorRejectsNegativeAndBeyondLength() {
        TextInput input = withText("abc");
        input.setCursor(1);
        IllegalArgumentException beyond = assertThrows(IllegalArgumentException.class, () -> input.setCursor(4));
        assertEquals("index out of range [0, 3]: 4", beyond.getMessage());
        IllegalArgumentException negative = assertThrows(IllegalArgumentException.class, () -> input.setCursor(-1));
        assertEquals("index out of range [0, 3]: -1", negative.getMessage());
        assertEquals(1, input.cursor());
        IllegalArgumentException empty = assertThrows(IllegalArgumentException.class,
                () -> new TextInput().setCursor(1));
        assertEquals("index out of range [0, 0]: 1", empty.getMessage());
    }

    @Test
    void setCursorInsideClusterMovesToClusterStart() {
        TextInput emoji = withText(str(GRINNING));
        emoji.setCursor(1);
        assertEquals(0, emoji.cursor());
        TextInput accent = withText(str('x', 'e', ACUTE));
        accent.setCursor(2);
        assertEquals(1, accent.cursor());
    }

    @Test
    void setPlaceholderSanitizesAndRejectsNull() {
        TextInput input = new TextInput();
        input.setPlaceholder("x\ty\033");
        assertEquals("x y", input.placeholder());
        assertEquals("", input.text());
        NullPointerException e = assertThrows(NullPointerException.class, () -> input.setPlaceholder(null));
        assertEquals("placeholder", e.getMessage());
        input.setPlaceholder("");
        assertEquals("", input.placeholder());
    }

    @Test
    void focusCallbacksToggleFocusAndReturnNone() {
        TextInput input = new TextInput();
        assertEquals(Cmd.none(), input.onFocusGained());
        assertTrue(input.isFocused());
        assertEquals(Cmd.none(), input.onFocusGained());
        assertTrue(input.isFocused());
        assertEquals(Cmd.none(), input.onFocusLost());
        assertFalse(input.isFocused());
        assertEquals(Cmd.none(), input.onFocusLost());
        assertFalse(input.isFocused());
    }

    @Test
    void onChangeAndOnSubmitRejectNullAndReturnThis() {
        TextInput input = new TextInput();
        assertSame(input, input.onChange(text -> Cmd.none()));
        assertSame(input, input.onSubmit(text -> Cmd.none()));
        NullPointerException change = assertThrows(NullPointerException.class, () -> input.onChange(null));
        assertEquals("listener", change.getMessage());
        NullPointerException submit = assertThrows(NullPointerException.class, () -> input.onSubmit(null));
        assertEquals("listener", submit.getMessage());
    }

    // Insertion

    @Test
    void charKeyInsertsAtCursor() {
        TextInput input = new TextInput();
        type(input, "ac");
        assertSame(DispatchResult.consumed(), input.handleKey(special(KeyEvent.SpecialKeyType.LEFT)));
        assertSame(DispatchResult.consumed(), input.handleKey(character('b')));
        assertEquals("abc", input.text());
        assertEquals(2, input.cursor());
    }

    @Test
    void charKeyWithShiftInserts() {
        TextInput input = new TextInput();
        assertTrue(input.handleKey(new KeyEvent.CharKey('A', Modifiers.SHIFT)).isConsumed());
        assertEquals("A", input.text());
        assertEquals(1, input.cursor());
    }

    @Test
    void charKeyWithAltControlOrMetaIsIgnoredOrBound() {
        TextInput input = withText("ab");
        assertSame(DispatchResult.ignored(), input.handleKey(new KeyEvent.CharKey('x', Modifiers.ALT)));
        assertSame(DispatchResult.ignored(), input.handleKey(new KeyEvent.CharKey('x', Modifiers.META)));
        assertSame(DispatchResult.ignored(), input.handleKey(new KeyEvent.CharKey('x', Modifiers.CONTROL)));
        assertSame(DispatchResult.ignored(),
                input.handleKey(new KeyEvent.CharKey('a', new Modifiers(true, false, true, false))));
        assertSame(DispatchResult.ignored(),
                input.handleKey(new KeyEvent.CharKey('a', new Modifiers(false, true, true, false))));
        assertEquals("ab", input.text());
        assertEquals(2, input.cursor());
        assertSame(DispatchResult.consumed(), input.handleKey(ctrl('a')));
        assertEquals(0, input.cursor());
        assertEquals("ab", input.text());
    }

    @Test
    void insertSupplementaryCodePointAdvancesTwoChars() {
        TextInput input = withText("ab");
        input.setCursor(1);
        assertTrue(input.handleKey(character(GRINNING)).isConsumed());
        assertEquals(str('a', GRINNING, 'b'), input.text());
        assertEquals(3, input.cursor());
    }

    @Test
    void insertRegionalIndicatorBeforeFlagRepairsAndCursorFollowsCluster() {
        TextInput input = withText(str(0x1F1E9, 0x1F1EA));
        input.setCursor(0);
        assertTrue(input.handleKey(character(0x1F1EB)).isConsumed());
        assertEquals(str(0x1F1EB, 0x1F1E9, 0x1F1EA), input.text());
        assertEquals(4, input.cursor());
        assertTrue(input.handleKey(special(KeyEvent.SpecialKeyType.RIGHT)).isConsumed());
        assertEquals(6, input.cursor());
    }

    @Test
    void insertBaseBeforeLoneCombiningMarkPutsCursorAfterMergedCluster() {
        TextInput input = withText(str(ACUTE, 'x'));
        input.setCursor(0);
        assertTrue(input.handleKey(character('e')).isConsumed());
        assertEquals(str('e', ACUTE, 'x'), input.text());
        assertEquals(2, input.cursor());
    }

    @Test
    void typingLineOrParagraphSeparatorSanitizesToASpace() {
        TextInput input = new TextInput();
        assertTrue(input.handleKey(character('a')).isConsumed());
        assertTrue(input.handleKey(character(0x2028)).isConsumed());
        assertTrue(input.handleKey(character(0x2029)).isConsumed());
        assertTrue(input.handleKey(character('b')).isConsumed());
        assertEquals("a  b", input.text());
        assertEquals(4, input.cursor());
    }

    // Deletion

    @Test
    void backspaceDeletesWholeCombiningCluster() {
        TextInput input = withText(str('a', 'e', ACUTE));
        assertSame(DispatchResult.consumed(), input.handleKey(special(KeyEvent.SpecialKeyType.BACKSPACE)));
        assertEquals("a", input.text());
        assertEquals(1, input.cursor());
    }

    @Test
    void backspaceDeletesWholeZwjSequence() {
        TextInput input = withText(str('x', 0x1F468, ZWJ, 0x1F469, ZWJ, 0x1F467));
        assertTrue(input.handleKey(special(KeyEvent.SpecialKeyType.BACKSPACE)).isConsumed());
        assertEquals("x", input.text());
        assertEquals(1, input.cursor());
    }

    @Test
    void controlBackspaceActsLikeBackspace() {
        TextInput input = withText("abc");
        assertTrue(input.handleKey(special(KeyEvent.SpecialKeyType.BACKSPACE, Modifiers.CONTROL)).isConsumed());
        assertEquals("ab", input.text());
        assertEquals(2, input.cursor());
    }

    @Test
    void deleteRemovesClusterAtCursor() {
        TextInput input = withText(str('a', GRINNING, 'b'));
        input.setCursor(1);
        assertSame(DispatchResult.consumed(), input.handleKey(special(KeyEvent.SpecialKeyType.DELETE)));
        assertEquals("ab", input.text());
        assertEquals(1, input.cursor());
    }

    @Test
    void backspaceThatMergesClustersMovesCursorToMergedStart() {
        TextInput input = withText(str(GRINNING, ZWJ, 'x', 0x1F469));
        input.setCursor(4);
        assertTrue(input.handleKey(special(KeyEvent.SpecialKeyType.BACKSPACE)).isConsumed());
        assertEquals(str(GRINNING, ZWJ, 0x1F469), input.text());
        assertEquals(0, input.cursor());
    }

    @Test
    void deleteThatMergesClustersMovesCursorToMergedStart() {
        TextInput input = withText(str(GRINNING, ZWJ, 'x', 0x1F469));
        input.setCursor(3);
        assertTrue(input.handleKey(special(KeyEvent.SpecialKeyType.DELETE)).isConsumed());
        assertEquals(str(GRINNING, ZWJ, 0x1F469), input.text());
        assertEquals(0, input.cursor());
    }

    @Test
    void controlUDeletesToStart() {
        TextInput input = withText("hello world");
        input.setCursor(6);
        assertSame(DispatchResult.consumed(), input.handleKey(ctrl('u')));
        assertEquals("world", input.text());
        assertEquals(0, input.cursor());
    }

    @Test
    void controlKDeletesToEnd() {
        TextInput input = withText("hello world");
        input.setCursor(5);
        assertSame(DispatchResult.consumed(), input.handleKey(ctrl('k')));
        assertEquals("hello", input.text());
        assertEquals(5, input.cursor());
    }

    @Test
    void controlWDeletesPreviousWord() {
        TextInput input = withText("foo bar  ");
        assertTrue(input.handleKey(ctrl('w')).isConsumed());
        assertEquals("foo ", input.text());
        assertEquals(4, input.cursor());
        assertTrue(input.handleKey(ctrl('w')).isConsumed());
        assertEquals("", input.text());
        assertEquals(0, input.cursor());
        TextInput middle = withText("one two");
        middle.setCursor(5);
        assertTrue(middle.handleKey(ctrl('w')).isConsumed());
        assertEquals("one wo", middle.text());
        assertEquals(4, middle.cursor());
    }

    @Test
    void altBackspaceDeletesPreviousWord() {
        TextInput input = withText("foo bar");
        assertTrue(input.handleKey(special(KeyEvent.SpecialKeyType.BACKSPACE, Modifiers.ALT)).isConsumed());
        assertEquals("foo ", input.text());
        assertEquals(4, input.cursor());
    }

    // Movement

    @Test
    void leftRightStepOverFlagAsOneUnit() {
        TextInput input = withText(str('a', 0x1F1E9, 0x1F1EA, 'b'));
        assertEquals(6, input.cursor());
        input.handleKey(special(KeyEvent.SpecialKeyType.LEFT));
        assertEquals(5, input.cursor());
        input.handleKey(special(KeyEvent.SpecialKeyType.LEFT));
        assertEquals(1, input.cursor());
        input.handleKey(special(KeyEvent.SpecialKeyType.LEFT));
        assertEquals(0, input.cursor());
        assertSame(DispatchResult.consumed(), input.handleKey(special(KeyEvent.SpecialKeyType.LEFT)));
        assertEquals(0, input.cursor());
        input.handleKey(special(KeyEvent.SpecialKeyType.RIGHT));
        assertEquals(1, input.cursor());
        input.handleKey(special(KeyEvent.SpecialKeyType.RIGHT));
        assertEquals(5, input.cursor());
        input.handleKey(special(KeyEvent.SpecialKeyType.RIGHT));
        assertEquals(6, input.cursor());
        assertSame(DispatchResult.consumed(), input.handleKey(special(KeyEvent.SpecialKeyType.RIGHT)));
        assertEquals(6, input.cursor());
    }

    @Test
    void homeEndAndControlAE() {
        TextInput input = withText("abc");
        assertSame(DispatchResult.consumed(), input.handleKey(special(KeyEvent.SpecialKeyType.HOME)));
        assertEquals(0, input.cursor());
        assertSame(DispatchResult.consumed(), input.handleKey(special(KeyEvent.SpecialKeyType.END)));
        assertEquals(3, input.cursor());
        assertSame(DispatchResult.consumed(), input.handleKey(ctrl('a')));
        assertEquals(0, input.cursor());
        assertSame(DispatchResult.consumed(), input.handleKey(ctrl('e')));
        assertEquals(3, input.cursor());
        assertEquals("abc", input.text());
    }

    @Test
    void controlAndAltLeftRightMoveByWord() {
        for (Modifiers modifiers : List.of(Modifiers.CONTROL, Modifiers.ALT)) {
            TextInput input = withText("foo  bar baz");
            KeyEvent left = special(KeyEvent.SpecialKeyType.LEFT, modifiers);
            KeyEvent right = special(KeyEvent.SpecialKeyType.RIGHT, modifiers);
            assertSame(DispatchResult.consumed(), input.handleKey(left));
            assertEquals(9, input.cursor());
            input.handleKey(left);
            assertEquals(5, input.cursor());
            input.handleKey(left);
            assertEquals(0, input.cursor());
            assertSame(DispatchResult.consumed(), input.handleKey(left));
            assertEquals(0, input.cursor());
            assertSame(DispatchResult.consumed(), input.handleKey(right));
            assertEquals(3, input.cursor());
            input.handleKey(right);
            assertEquals(8, input.cursor());
            input.handleKey(right);
            assertEquals(12, input.cursor());
            assertSame(DispatchResult.consumed(), input.handleKey(right));
            assertEquals(12, input.cursor());
        }
    }

    @Test
    void wordMovementTreatsNbspAsWhitespace() {
        TextInput input = withText("foo\240bar");
        input.handleKey(special(KeyEvent.SpecialKeyType.LEFT, Modifiers.CONTROL));
        assertEquals(4, input.cursor());
        input.handleKey(special(KeyEvent.SpecialKeyType.LEFT, Modifiers.CONTROL));
        assertEquals(0, input.cursor());
        input.handleKey(special(KeyEvent.SpecialKeyType.RIGHT, Modifiers.CONTROL));
        assertEquals(3, input.cursor());
    }

    // Consumption

    @Test
    void recognisedNoOpKeysAreConsumedWithoutListener() {
        AtomicInteger calls = new AtomicInteger();
        TextInput empty = new TextInput().onChange(text -> {
            calls.incrementAndGet();
            return Cmd.quit();
        });
        assertSame(DispatchResult.consumed(), empty.handleKey(special(KeyEvent.SpecialKeyType.BACKSPACE)));
        assertSame(DispatchResult.consumed(), empty.handleKey(special(KeyEvent.SpecialKeyType.DELETE)));
        assertSame(DispatchResult.consumed(), empty.handleKey(ctrl('w')));
        assertSame(DispatchResult.consumed(), empty.handleKey(ctrl('u')));
        assertSame(DispatchResult.consumed(), empty.handleKey(ctrl('k')));

        TextInput input = withText("ab").onChange(text -> {
            calls.incrementAndGet();
            return Cmd.quit();
        });
        assertSame(DispatchResult.consumed(), input.handleKey(special(KeyEvent.SpecialKeyType.DELETE)));
        assertSame(DispatchResult.consumed(), input.handleKey(special(KeyEvent.SpecialKeyType.RIGHT)));
        assertSame(DispatchResult.consumed(), input.handleKey(ctrl('k')));
        input.setCursor(0);
        assertSame(DispatchResult.consumed(), input.handleKey(special(KeyEvent.SpecialKeyType.BACKSPACE)));
        assertSame(DispatchResult.consumed(), input.handleKey(special(KeyEvent.SpecialKeyType.LEFT)));
        assertSame(DispatchResult.consumed(), input.handleKey(ctrl('u')));
        assertSame(DispatchResult.consumed(), input.handleKey(ctrl('w')));
        assertSame(DispatchResult.consumed(),
                input.handleKey(special(KeyEvent.SpecialKeyType.BACKSPACE, Modifiers.ALT)));
        assertEquals("ab", input.text());
        assertEquals(0, calls.get());
    }

    @Test
    void tabAndShiftTabAreIgnored() {
        TextInput input = withText("ab");
        assertSame(DispatchResult.ignored(), input.handleKey(special(KeyEvent.SpecialKeyType.TAB)));
        assertSame(DispatchResult.ignored(), input.handleKey(special(KeyEvent.SpecialKeyType.TAB, Modifiers.SHIFT)));
        assertSame(DispatchResult.ignored(),
                input.handleKey(special(KeyEvent.SpecialKeyType.TAB, Modifiers.CONTROL)));
        assertEquals("ab", input.text());
    }

    @Test
    void enterWithoutSubmitListenerIsIgnored() {
        TextInput input = withText("ab").onChange(text -> Cmd.quit());
        assertSame(DispatchResult.ignored(), input.handleKey(special(KeyEvent.SpecialKeyType.ENTER)));
        assertEquals("ab", input.text());
    }

    @Test
    void modifiedEnterIsIgnored() {
        AtomicInteger calls = new AtomicInteger();
        TextInput input = withText("ab").onSubmit(text -> {
            calls.incrementAndGet();
            return Cmd.quit();
        });
        assertSame(DispatchResult.ignored(), input.handleKey(special(KeyEvent.SpecialKeyType.ENTER, Modifiers.ALT)));
        assertSame(DispatchResult.ignored(),
                input.handleKey(special(KeyEvent.SpecialKeyType.ENTER, Modifiers.CONTROL)));
        assertSame(DispatchResult.ignored(),
                input.handleKey(special(KeyEvent.SpecialKeyType.ENTER, Modifiers.SHIFT)));
        assertEquals(0, calls.get());
    }

    @Test
    void upDownPageEscapeInsertFunctionKeysAreIgnored() {
        TextInput input = withText("ab");
        input.setCursor(1);
        for (KeyEvent.SpecialKeyType type : List.of(KeyEvent.SpecialKeyType.UP, KeyEvent.SpecialKeyType.DOWN,
                KeyEvent.SpecialKeyType.PAGE_UP, KeyEvent.SpecialKeyType.PAGE_DOWN,
                KeyEvent.SpecialKeyType.ESCAPE, KeyEvent.SpecialKeyType.INSERT)) {
            assertSame(DispatchResult.ignored(), input.handleKey(special(type)), type.name());
        }
        assertSame(DispatchResult.ignored(), input.handleKey(new KeyEvent.FunctionKey(1, Modifiers.NONE)));
        assertSame(DispatchResult.ignored(), input.handleKey(new KeyEvent.FunctionKey(12, Modifiers.SHIFT)));
        assertEquals("ab", input.text());
        assertEquals(1, input.cursor());
    }

    @Test
    void editingKeysWithOtherModifiersAreIgnored() {
        TextInput input = withText("ab cd");
        input.setCursor(3);
        assertSame(DispatchResult.ignored(), input.handleKey(special(KeyEvent.SpecialKeyType.LEFT, Modifiers.SHIFT)));
        assertSame(DispatchResult.ignored(), input.handleKey(special(KeyEvent.SpecialKeyType.RIGHT, Modifiers.META)));
        assertSame(DispatchResult.ignored(), input.handleKey(special(KeyEvent.SpecialKeyType.HOME, Modifiers.CONTROL)));
        assertSame(DispatchResult.ignored(), input.handleKey(special(KeyEvent.SpecialKeyType.END, Modifiers.SHIFT)));
        assertSame(DispatchResult.ignored(), input.handleKey(special(KeyEvent.SpecialKeyType.DELETE,
                Modifiers.CONTROL)));
        assertSame(DispatchResult.ignored(),
                input.handleKey(special(KeyEvent.SpecialKeyType.BACKSPACE, Modifiers.SHIFT)));
        assertSame(DispatchResult.ignored(),
                input.handleKey(special(KeyEvent.SpecialKeyType.LEFT, new Modifiers(false, true, true, false))));
        assertEquals("ab cd", input.text());
        assertEquals(3, input.cursor());
    }

    @Test
    void otherControlLettersAreIgnored() {
        TextInput input = withText("ab");
        for (char letter : new char[] {'b', 'c', 'd', 'f', 'h', 'j', 'x', 'z', ' '}) {
            assertSame(DispatchResult.ignored(), input.handleKey(ctrl(letter)), "Ctrl+" + letter);
        }
        assertEquals("ab", input.text());
        assertEquals(2, input.cursor());
    }

    // Listeners

    @Test
    void changeListenerCalledOnceWithNewTextAndItsCommandIsReturned() {
        List<String> seen = new ArrayList<>();
        Cmd marker = Cmd.quit();
        TextInput input = withText("ac").onChange(text -> {
            seen.add(text);
            return marker;
        });
        input.setCursor(1);
        DispatchResult typed = input.handleKey(character('b'));
        assertEquals(new DispatchResult.Consumed(marker), typed);
        assertEquals(List.of("abc"), seen);
        DispatchResult deleted = input.handleKey(special(KeyEvent.SpecialKeyType.DELETE));
        assertEquals(new DispatchResult.Consumed(marker), deleted);
        assertEquals(List.of("abc", "ab"), seen);
        DispatchResult pasted = input.handlePaste(new PasteEvent("xy"));
        assertEquals(new DispatchResult.Consumed(marker), pasted);
        assertEquals(List.of("abc", "ab", "abxy"), seen);
    }

    @Test
    void changeListenerSeesStateAfterTheChange() {
        List<String> seen = new ArrayList<>();
        TextInput input = new TextInput();
        input.onChange(text -> {
            seen.add(input.text() + "|" + input.cursor());
            return Cmd.none();
        });
        type(input, "ab");
        assertEquals(List.of("a|1", "ab|2"), seen);
    }

    @Test
    void changeListenerNotCalledForCursorMoves() {
        AtomicInteger calls = new AtomicInteger();
        TextInput input = withText("foo bar").onChange(text -> {
            calls.incrementAndGet();
            return Cmd.quit();
        });
        for (KeyEvent key : List.of(special(KeyEvent.SpecialKeyType.LEFT), special(KeyEvent.SpecialKeyType.HOME),
                special(KeyEvent.SpecialKeyType.RIGHT), special(KeyEvent.SpecialKeyType.END), ctrl('a'), ctrl('e'),
                special(KeyEvent.SpecialKeyType.LEFT, Modifiers.CONTROL),
                special(KeyEvent.SpecialKeyType.RIGHT, Modifiers.ALT))) {
            assertSame(DispatchResult.consumed(), input.handleKey(key));
        }
        assertEquals(0, calls.get());
    }

    @Test
    void submitListenerReceivesTextAndItsCommandIsReturned() {
        List<String> seen = new ArrayList<>();
        Cmd marker = Cmd.quit();
        TextInput input = withText("hello").onSubmit(text -> {
            seen.add(text);
            return marker;
        });
        DispatchResult result = input.handleKey(special(KeyEvent.SpecialKeyType.ENTER));
        assertEquals(new DispatchResult.Consumed(marker), result);
        assertEquals(List.of("hello"), seen);
        assertEquals("hello", input.text());
    }

    @Test
    void submitListenerMayClearTheInput() {
        TextInput input = withText("hello");
        input.onSubmit(text -> {
            input.setText("");
            return Cmd.none();
        });
        assertTrue(input.handleKey(special(KeyEvent.SpecialKeyType.ENTER)).isConsumed());
        assertEquals("", input.text());
        assertEquals(0, input.cursor());
    }

    @Test
    void changeListenerCallingSetTextDoesNotLoop() {
        AtomicInteger calls = new AtomicInteger();
        TextInput input = new TextInput();
        input.onChange(text -> {
            calls.incrementAndGet();
            input.setText(text.toUpperCase(Locale.ROOT));
            input.setCursor(0);
            return Cmd.none();
        });
        type(input, "a");
        assertEquals("A", input.text());
        assertEquals(0, input.cursor());
        assertEquals(1, calls.get());
    }

    @Test
    void changeListenerReturningNullThrowsAfterEditApplied() {
        TextInput input = new TextInput().onChange(text -> null);
        NullPointerException e = assertThrows(NullPointerException.class, () -> input.handleKey(character('a')));
        assertEquals("onChange listener returned null", e.getMessage());
        assertEquals("a", input.text());
        assertEquals(1, input.cursor());
        NullPointerException paste = assertThrows(NullPointerException.class,
                () -> input.handlePaste(new PasteEvent("b")));
        assertEquals("onChange listener returned null", paste.getMessage());
        assertEquals("ab", input.text());
    }

    @Test
    void submitListenerReturningNullThrows() {
        TextInput input = withText("x").onSubmit(text -> null);
        NullPointerException e = assertThrows(NullPointerException.class,
                () -> input.handleKey(special(KeyEvent.SpecialKeyType.ENTER)));
        assertEquals("onSubmit listener returned null", e.getMessage());
    }

    @Test
    void listenerExceptionPropagatesAfterEditApplied() {
        IllegalStateException failure = new IllegalStateException("boom");
        TextInput input = withText("ab").onChange(text -> {
            throw failure;
        });
        IllegalStateException thrown = assertThrows(IllegalStateException.class,
                () -> input.handleKey(special(KeyEvent.SpecialKeyType.BACKSPACE)));
        assertSame(failure, thrown);
        assertEquals("a", input.text());
        assertEquals(1, input.cursor());
        TextInput submitting = withText("s").onSubmit(text -> {
            throw failure;
        });
        assertSame(failure, assertThrows(IllegalStateException.class,
                () -> submitting.handleKey(special(KeyEvent.SpecialKeyType.ENTER))));
    }

    @Test
    void secondListenerReplacesFirst() {
        List<String> seen = new ArrayList<>();
        TextInput input = new TextInput();
        input.onChange(text -> {
            seen.add("first " + text);
            return Cmd.none();
        });
        input.onChange(text -> {
            seen.add("second " + text);
            return Cmd.none();
        });
        input.onSubmit(text -> {
            seen.add("submit first");
            return Cmd.none();
        });
        input.onSubmit(text -> {
            seen.add("submit second");
            return Cmd.none();
        });
        type(input, "x");
        DispatchResult ignored = input.handleKey(special(KeyEvent.SpecialKeyType.ENTER));
        assertEquals(List.of("second x", "submit second"), seen);
    }

    // Paste

    @Test
    void pasteInsertsSanitizedTextAtCursor() {
        TextInput input = withText("[]");
        input.setCursor(1);
        DispatchResult result = input.handlePaste(new PasteEvent("a\r\nb\rc\nd\te\033[31mf"));
        assertSame(DispatchResult.consumed(), result);
        assertEquals("[a b c d e[31mf]", input.text());
        assertEquals(15, input.cursor());
    }

    @Test
    void pasteOfUnpairedSurrogateInsertsReplacementCharacter() {
        TextInput input = new TextInput();
        assertTrue(input.handlePaste(new PasteEvent(String.valueOf((char) 0xD800))).isConsumed());
        assertEquals(str(0xFFFD), input.text());
        assertEquals(1, input.cursor());
    }

    @Test
    void emptyPasteIsConsumedWithoutListener() {
        AtomicInteger calls = new AtomicInteger();
        TextInput input = withText("ab").onChange(text -> {
            calls.incrementAndGet();
            return Cmd.quit();
        });
        input.setCursor(1);
        assertSame(DispatchResult.consumed(), input.handlePaste(new PasteEvent("")));
        assertEquals("ab", input.text());
        assertEquals(1, input.cursor());
        assertEquals(0, calls.get());
    }

    @Test
    void pasteOfOnlyControlsChangesNothing() {
        AtomicInteger calls = new AtomicInteger();
        TextInput input = withText("ab").onChange(text -> {
            calls.incrementAndGet();
            return Cmd.quit();
        });
        assertSame(DispatchResult.consumed(), input.handlePaste(new PasteEvent("\033\177\000")));
        assertEquals("ab", input.text());
        assertEquals(2, input.cursor());
        assertEquals(0, calls.get());
    }

    @Test
    void largePasteIsInsertedInOneEdit() {
        AtomicInteger calls = new AtomicInteger();
        TextInput input = withText("<>").onChange(text -> {
            calls.incrementAndGet();
            return Cmd.none();
        });
        input.setCursor(1);
        String paste = ("a" + str(HAN)).repeat(50_000);
        assertTrue(input.handlePaste(new PasteEvent(paste)).isConsumed());
        assertEquals(1, calls.get());
        assertEquals(100_002, input.text().length());
        assertEquals(100_001, input.cursor());
        assertEquals("<>", input.text().charAt(0) + "" + input.text().charAt(100_001));
    }

    @Test
    void pasteRejectsNull() {
        TextInput input = new TextInput();
        NullPointerException e = assertThrows(NullPointerException.class, () -> input.handlePaste(null));
        assertEquals("paste", e.getMessage());
    }

    @Test
    void handleKeyRejectsNull() {
        TextInput input = new TextInput();
        NullPointerException e = assertThrows(NullPointerException.class, () -> input.handleKey(null));
        assertEquals("key", e.getMessage());
    }

    @Test
    void pasteWorksThroughFocusRing() {
        TextInput input = withText("ab");
        FocusRing ring = new FocusRing();
        Cmd ignored = ring.add(input);
        assertTrue(input.isFocused());
        DispatchResult result = ring.dispatch(new PasteEvent("c\nd"));
        assertSame(DispatchResult.consumed(), result);
        assertEquals("abc d", input.text());
    }

    // Rendering

    @Test
    void renderRejectsNullsInOrder() {
        TextInput input = new TextInput();
        ScreenBuffer screen = new ScreenBuffer(5, 1);
        Region region = new Region(0, 0, 5, 1);
        assertEquals("screen", assertThrows(NullPointerException.class,
                () -> input.render(null, null, null)).getMessage());
        assertEquals("region", assertThrows(NullPointerException.class,
                () -> input.render(screen, null, null)).getMessage());
        assertEquals("theme", assertThrows(NullPointerException.class,
                () -> input.render(screen, region, null)).getMessage());
    }

    @Test
    void renderEmptyRegionDrawsNothingAndKeepsCursor() {
        TextInput input = withText("abc");
        Cmd ignored = input.onFocusGained();
        ScreenBuffer screen = filled(10, 2);
        screen.setCursor(new Position(7, 1));
        input.render(screen, new Region(0, 0, 0, 1), THEME);
        input.render(screen, new Region(0, 0, 5, 0), THEME);
        assertEquals("zzzzzzzzzz", row(screen, 0, 0, 10));
        assertEquals("zzzzzzzzzz", row(screen, 1, 0, 10));
        assertEquals(Style.DEFAULT, screen.get(0, 0).style());
        assertEquals(at(7, 1), screen.cursor());
    }

    @Test
    void renderFillsWholeRegionWithBaseStyle() {
        TextInput input = withText("ab");
        ScreenBuffer screen = filled(6, 3);
        input.render(screen, new Region(1, 0, 4, 2), THEME);
        assertEquals("zab  z", row(screen, 0, 0, 6));
        assertEquals("z    z", row(screen, 1, 0, 6));
        assertEquals("zzzzzz", row(screen, 2, 0, 6));
        for (int y = 0; y < 2; y++) {
            for (int x = 1; x < 5; x++) {
                assertEquals(BASE, screen.get(x, y).style(), "cell " + x + "," + y);
            }
        }
        assertEquals(Style.DEFAULT, screen.get(0, 0).style());
        assertEquals(Style.DEFAULT, screen.get(5, 1).style());
        assertEquals(Optional.empty(), screen.cursor());
    }

    @Test
    void renderDrawsTextAtRegionOrigin() {
        TextInput input = withText("hi");
        ScreenBuffer screen = new ScreenBuffer(10, 3);
        input.render(screen, new Region(3, 1, 5, 1), THEME);
        assertEquals("h", screen.get(3, 1).symbol());
        assertEquals("i", screen.get(4, 1).symbol());
        assertEquals(" ", screen.get(5, 1).symbol());
        assertEquals(Cell.BLANK, screen.get(2, 1));
        assertEquals(Cell.BLANK, screen.get(3, 0));
    }

    @Test
    void renderDoesNotSpillWideClusterPastRegionEdge() {
        TextInput input = withText(str('a', 'b', HAN));
        input.setCursor(0);
        ScreenBuffer screen = filled(10, 1);
        input.render(screen, new Region(2, 0, 3, 1), THEME);
        assertEquals("zzab zzzzz", row(screen, 0, 0, 10));
        assertEquals(BASE, screen.get(4, 0).style());
        assertFalse(screen.get(5, 0).isContinuation());
        assertEquals(new Cell("z", Style.DEFAULT), screen.get(5, 0));
    }

    @Test
    void renderRegionPastBufferEdgeDoesNotThrow() {
        TextInput input = withText("abcdef");
        Cmd ignored = input.onFocusGained();
        ScreenBuffer screen = filled(10, 1);
        input.render(screen, new Region(8, 0, 5, 1), THEME);
        assertEquals("zzzzzzzzcd", row(screen, 0, 0, 10));
        assertEquals(Optional.empty(), screen.cursor());
    }

    @Test
    void renderRegionRowOutsideBufferDoesNotThrow() {
        TextInput input = withText("abc");
        Cmd ignored = input.onFocusGained();
        input.setPlaceholder("hint");
        ScreenBuffer screen = new ScreenBuffer(10, 3);
        input.render(screen, new Region(0, 5, 5, 1), THEME);
        assertEquals(new ScreenBuffer(10, 3).toFrame(), screen.toFrame());
        assertEquals(Optional.empty(), screen.cursor());
    }

    @Test
    void unfocusedRenderSetsNoCursorAndKeepsExistingCursor() {
        TextInput input = withText("abc");
        ScreenBuffer screen = new ScreenBuffer(10, 1);
        input.render(screen, new Region(0, 0, 5, 1), THEME);
        assertEquals(Optional.empty(), screen.cursor());
        screen.setCursor(new Position(9, 0));
        input.render(screen, new Region(0, 0, 5, 1), THEME);
        assertEquals(at(9, 0), screen.cursor());
        assertEquals(Cmd.none(), input.onFocusGained());
        assertEquals(Cmd.none(), input.onFocusLost());
        input.render(screen, new Region(0, 0, 5, 1), THEME);
        assertEquals(at(9, 0), screen.cursor());
    }

    @Test
    void focusedRenderPlacesCursorAtCursorColumn() {
        TextInput input = withText("abc");
        input.setCursor(1);
        Cmd ignored = input.onFocusGained();
        ScreenBuffer screen = new ScreenBuffer(20, 3);
        screen.setCursor(new Position(0, 0));
        input.render(screen, new Region(2, 1, 10, 1), THEME);
        assertEquals(at(3, 1), screen.cursor());
        assertEquals("abc", row(screen, 1, 2, 5));
    }

    @Test
    void cursorAfterWideCharacterIsTwoColumnsRight() {
        TextInput input = withText(str(HAN));
        ScreenBuffer screen = renderFocused(input, 10);
        assertEquals(str(HAN), screen.get(0, 0).symbol());
        assertTrue(screen.get(1, 0).isContinuation());
        assertEquals(at(2, 0), screen.cursor());
    }

    @Test
    void endOfLongTextReservesLastColumnForCursor() {
        TextInput input = withText("abcdefgh");
        ScreenBuffer screen = renderFocused(input, 5);
        assertEquals("efgh ", row(screen, 0, 0, 5));
        assertEquals(at(4, 0), screen.cursor());
    }

    @Test
    void textThatFitsExactlyScrollsOnlyWithCursorAtEnd() {
        TextInput input = withText("abcde");
        input.setCursor(4);
        ScreenBuffer screen = renderFocused(input, 5);
        assertEquals("abcde", row(screen, 0, 0, 5));
        assertEquals(at(4, 0), screen.cursor());
        input.handleKey(special(KeyEvent.SpecialKeyType.END));
        ScreenBuffer end = renderFocused(input, 5);
        assertEquals("bcde ", row(end, 0, 0, 5));
        assertEquals(at(4, 0), end.cursor());
    }

    @Test
    void scrollWindowIsSticky() {
        TextInput input = withText("abcdefgh");
        assertEquals("efgh ", row(renderFocused(input, 5), 0, 0, 5));

        input.handleKey(special(KeyEvent.SpecialKeyType.LEFT));
        ScreenBuffer left = renderFocused(input, 5);
        assertEquals("efgh ", row(left, 0, 0, 5));
        assertEquals(at(3, 0), left.cursor());

        input.handleKey(special(KeyEvent.SpecialKeyType.HOME));
        ScreenBuffer home = renderFocused(input, 5);
        assertEquals("abcde", row(home, 0, 0, 5));
        assertEquals(at(0, 0), home.cursor());

        input.handleKey(special(KeyEvent.SpecialKeyType.RIGHT));
        input.handleKey(special(KeyEvent.SpecialKeyType.RIGHT));
        ScreenBuffer right = renderFocused(input, 5);
        assertEquals("abcde", row(right, 0, 0, 5));
        assertEquals(at(2, 0), right.cursor());

        input.handleKey(special(KeyEvent.SpecialKeyType.END));
        ScreenBuffer end = renderFocused(input, 5);
        assertEquals("efgh ", row(end, 0, 0, 5));
        assertEquals(at(4, 0), end.cursor());

        input.setCursor(3);
        ScreenBuffer back = renderFocused(input, 5);
        assertEquals("defgh", row(back, 0, 0, 5));
        assertEquals(at(0, 0), back.cursor());
    }

    @Test
    void deletingAtEndPullsWindowLeft() {
        TextInput input = withText("abcdefgh");
        assertEquals("efgh ", row(renderFocused(input, 5), 0, 0, 5));
        input.handleKey(special(KeyEvent.SpecialKeyType.BACKSPACE));
        ScreenBuffer screen = renderFocused(input, 5);
        assertEquals("abcdefg", input.text());
        assertEquals("defg ", row(screen, 0, 0, 5));
        assertEquals(at(4, 0), screen.cursor());
    }

    @Test
    void scrollAlignsToWideClusterStart() {
        TextInput input = withText(str(HAN, ZI, WEN));
        ScreenBuffer screen = renderFocused(input, 4);
        assertEquals(str(WEN), screen.get(0, 0).symbol());
        assertTrue(screen.get(1, 0).isContinuation());
        assertEquals(" ", screen.get(2, 0).symbol());
        assertEquals(" ", screen.get(3, 0).symbol());
        assertEquals(at(2, 0), screen.cursor());
    }

    @Test
    void tooNarrowRegionsShowCursorOnly() {
        TextInput wide = withText(str('a', HAN));
        Cmd ignored = wide.onFocusGained();
        ScreenBuffer screen = filled(5, 1);
        wide.render(screen, new Region(0, 0, 2, 1), THEME);
        assertEquals("  zzz", row(screen, 0, 0, 5));
        assertEquals(at(0, 0), screen.cursor());

        TextInput narrow = withText("ab");
        narrow.setCursor(1);
        ScreenBuffer one = renderFocused(narrow, 1);
        assertEquals("b", one.get(0, 0).symbol());
        assertEquals(at(0, 0), one.cursor());
    }

    @Test
    void shrinkingRegionReclampsScroll() {
        TextInput input = withText("abcdefghij");
        ScreenBuffer narrow = renderFocused(input, 5);
        assertEquals("ghij ", row(narrow, 0, 0, 5));
        ScreenBuffer wider = renderFocused(input, 8);
        assertEquals("defghij ", row(wider, 0, 0, 8));
        assertEquals(at(7, 0), wider.cursor());
        ScreenBuffer whole = renderFocused(input, 10);
        assertEquals("bcdefghij ", row(whole, 0, 0, 10));
        assertEquals(at(9, 0), whole.cursor());
        ScreenBuffer narrowAgain = renderFocused(input, 5);
        assertEquals("ghij ", row(narrowAgain, 0, 0, 5));
        assertEquals(at(4, 0), narrowAgain.cursor());
    }

    @Test
    void staleScrollColumnInsideWideClusterIsRealigned() {
        TextInput input = withText("abcdef");
        assertEquals("def ", row(renderFocused(input, 4), 0, 0, 4));
        input.setText(str('a', 'b', HAN, ZI, HAN));
        input.setCursor(4);
        ScreenBuffer screen = renderFocused(input, 4);
        assertEquals(str(ZI), screen.get(0, 0).symbol());
        assertEquals(str(HAN), screen.get(2, 0).symbol());
        assertEquals(at(2, 0), screen.cursor());
    }

    @Test
    void zeroWidthClusterAtStartIsNotDrawn() {
        TextInput input = withText(str(ZWSP, 'a', 'b'));
        ScreenBuffer screen = renderFocused(input, 5);
        assertEquals("ab   ", row(screen, 0, 0, 5));
        input.handleKey(special(KeyEvent.SpecialKeyType.HOME));
        input.handleKey(special(KeyEvent.SpecialKeyType.RIGHT));
        assertEquals(1, input.cursor());
        ScreenBuffer moved = renderFocused(input, 5);
        assertEquals(at(0, 0), moved.cursor());

        TextInput mark = withText(str(ACUTE, 'x'));
        ScreenBuffer marked = renderFocused(mark, 5);
        assertEquals("x    ", row(marked, 0, 0, 5));
        assertEquals(at(1, 0), marked.cursor());
    }

    @Test
    void placeholderShownDimWhenEmpty() {
        TextInput input = new TextInput();
        input.setPlaceholder("Name");
        ScreenBuffer screen = new ScreenBuffer(8, 1);
        input.render(screen, new Region(0, 0, 6, 1), THEME);
        assertEquals("Name  ", row(screen, 0, 0, 6));
        for (int x = 0; x < 4; x++) {
            assertEquals(BASE.withDim(true), screen.get(x, 0).style());
        }
        assertEquals(BASE, screen.get(4, 0).style());
        assertEquals(Optional.empty(), screen.cursor());
    }

    @Test
    void placeholderHiddenWhenTextPresent() {
        TextInput input = withText("x");
        input.setPlaceholder("Name");
        ScreenBuffer screen = new ScreenBuffer(6, 1);
        input.render(screen, new Region(0, 0, 6, 1), THEME);
        assertEquals("x     ", row(screen, 0, 0, 6));
        assertEquals(BASE, screen.get(0, 0).style());
        assertEquals(BASE, screen.get(1, 0).style());
    }

    @Test
    void placeholderClippedAtRegionEdge() {
        TextInput input = new TextInput();
        input.setPlaceholder(str('a', 'b', HAN));
        ScreenBuffer screen = filled(6, 1);
        input.render(screen, new Region(0, 0, 3, 1), THEME);
        assertEquals("ab zzz", row(screen, 0, 0, 6));
        assertFalse(screen.get(3, 0).isContinuation());
        TextInput longer = new TextInput();
        longer.setPlaceholder("Type a message");
        ScreenBuffer clipped = filled(6, 1);
        longer.render(clipped, new Region(1, 0, 4, 1), THEME);
        assertEquals("zTypez", row(clipped, 0, 0, 6));
    }

    @Test
    void focusedEmptyInputPutsCursorAtRegionX() {
        TextInput input = new TextInput();
        input.setPlaceholder("Name");
        Cmd ignored = input.onFocusGained();
        ScreenBuffer screen = new ScreenBuffer(12, 4);
        input.render(screen, new Region(4, 2, 5, 1), THEME);
        assertEquals(at(4, 2), screen.cursor());
        assertEquals("Name ", row(screen, 2, 4, 9));
    }

    @Test
    void renderTwiceGivesEqualFrames() {
        TextInput input = withText("abcdefghijkl");
        input.setCursor(6);
        Cmd ignored = input.onFocusGained();
        ScreenBuffer first = new ScreenBuffer(10, 2);
        input.render(first, new Region(1, 1, 5, 1), THEME);
        ScreenBuffer second = new ScreenBuffer(10, 2);
        input.render(second, new Region(1, 1, 5, 1), THEME);
        assertEquals(first.toFrame(), second.toFrame());
        ScreenBuffer third = new ScreenBuffer(10, 2);
        input.render(third, new Region(1, 1, 5, 1), THEME);
        assertEquals(first.toFrame(), third.toFrame());
    }

    @Test
    void renderUsesThemeColors() {
        Theme light = Theme.light();
        TextInput input = withText("x");
        ScreenBuffer screen = new ScreenBuffer(3, 1);
        input.render(screen, new Region(0, 0, 3, 1), light);
        Style text = screen.get(0, 0).style();
        assertEquals(light.foreground(), text.foreground());
        assertEquals(light.background(), text.background());
        assertEquals(light.baseStyle(), screen.get(2, 0).style());
    }

    @Test
    void renderDoesNotChangeTextOrCallListeners() {
        AtomicInteger calls = new AtomicInteger();
        TextInput input = withText("abcdefgh").onChange(text -> {
            calls.incrementAndGet();
            return Cmd.none();
        }).onSubmit(text -> {
            calls.incrementAndGet();
            return Cmd.none();
        });
        input.setCursor(2);
        ScreenBuffer screen = renderFocused(input, 3);
        assertEquals("abcdefgh", input.text());
        assertEquals(2, input.cursor());
        assertEquals(0, calls.get());
        assertEquals(at(2, 0), screen.cursor());
    }

    // Integration with the ring

    @Test
    void focusRingTabMovesFocusAwayFromInput() {
        TextInput first = new TextInput();
        TextInput second = new TextInput();
        FocusRing ring = new FocusRing();
        assertEquals(Cmd.none(), ring.add(first));
        assertEquals(Cmd.none(), ring.add(second));
        assertTrue(first.isFocused());
        assertFalse(second.isFocused());

        DispatchResult typed = ring.dispatch(character('a'));
        assertTrue(typed.isConsumed());
        assertEquals("a", first.text());

        DispatchResult tab = ring.dispatch(special(KeyEvent.SpecialKeyType.TAB));
        assertTrue(tab.isConsumed());
        assertFalse(first.isFocused());
        assertTrue(second.isFocused());
        assertEquals(Optional.of(second), ring.focused());

        DispatchResult back = ring.dispatch(special(KeyEvent.SpecialKeyType.TAB, Modifiers.SHIFT));
        assertTrue(back.isConsumed());
        assertTrue(first.isFocused());
        assertFalse(second.isFocused());
    }

    @Test
    void rendersTextAfterALongRunOfZeroWidthCharacters() {
        final TextInput input = withText("\u200B".repeat(100_000) + "abc");
        input.handleKey(special(KeyEvent.SpecialKeyType.HOME));

        final ScreenBuffer screen = renderFocused(input, 6);

        assertEquals("abc   ", row(screen, 0, 0, 6));
        assertEquals(at(0, 0), screen.cursor());
    }

    @Test
    void editsInALongLineKeepTheTextAndTheCursor() {
        final String flag = "\uD83C\uDDE9\uD83C\uDDEA";
        final TextInput input = withText(("\u6F22b" + flag).repeat(50_000));
        input.handleKey(special(KeyEvent.SpecialKeyType.HOME));
        for (int i = 0; i < 3; i++) {
            input.handleKey(special(KeyEvent.SpecialKeyType.RIGHT));
        }

        type(input, "\uD83C\uDDEBx");
        input.handleKey(special(KeyEvent.SpecialKeyType.BACKSPACE));

        assertEquals("\u6F22b" + flag + "\uD83C\uDDEB" + ("\u6F22b" + flag).repeat(49_999), input.text());
        assertEquals(8, input.cursor());
    }
}

package de.splatgames.aether.tui.widgets;

import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.KeyEvent.SpecialKeyType;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.Frame;
import de.splatgames.aether.tui.render.Position;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.HoverTracker;
import de.splatgames.aether.tui.view.Hoverable;
import de.splatgames.aether.tui.view.Region;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers selection, keys, layout, overflow scrolling, mouse and hover handling and rendering of
 * {@link TabBar}. Most tests use the titles "One", "Two" and "Three", whose tabs are 5, 5 and 7
 * columns wide.
 */
class TabBarTest {

    @NotNull
    private static final Theme THEME = Theme.dark();
    @NotNull
    private static final Style BASE = THEME.baseStyle();
    @NotNull
    private static final Style FOCUSED = BASE.withForeground(THEME.accent()).withReverse(true);
    @NotNull
    private static final Style UNFOCUSED = BASE.withForeground(THEME.accent()).withBold(true);
    @NotNull
    private static final Style MARK = Style.DEFAULT.withItalic(true);

    @NotNull
    private static KeyEvent key(@NotNull final SpecialKeyType type) {
        return new KeyEvent.SpecialKey(type, Modifiers.NONE);
    }

    @NotNull
    private static MouseEvent mouse(@NotNull final MouseEvent.Action action, @NotNull final MouseEvent.Button button,
                                    final int x, final int y) {
        return new MouseEvent(action, button, x, y, Modifiers.NONE);
    }

    @NotNull
    private static MouseEvent press(final int x, final int y) {
        return mouse(MouseEvent.Action.PRESS, MouseEvent.Button.LEFT, x, y);
    }

    @NotNull
    private static MouseEvent move(final int x, final int y) {
        return mouse(MouseEvent.Action.MOVE, MouseEvent.Button.NONE, x, y);
    }

    @NotNull
    private static TabBar bar(@NotNull final String... titles) {
        TabBar bar = new TabBar();
        bar.setTabs(List.of(titles));
        return bar;
    }

    @NotNull
    private static TabBar threeTabs() {
        return bar("One", "Two", "Three");
    }

    @NotNull
    private static ScreenBuffer marked(final int width, final int height) {
        ScreenBuffer screen = new ScreenBuffer(width, height);
        screen.fill(0, 0, width, height, new Cell("x", MARK));
        return screen;
    }

    @NotNull
    private static String row(@NotNull final ScreenBuffer screen, final int y) {
        return screen.toFrame().rowText(y);
    }

    @NotNull
    private static Cmd consumedCommand(@NotNull final DispatchResult result) {
        assertTrue(result.isConsumed(), "expected a consumed result");
        return ((DispatchResult.Consumed) result).command();
    }

    private static void assertRowStyle(@NotNull final ScreenBuffer screen, final int y, final int from, final int to,
                                       @NotNull final Style style) {
        for (int x = from; x < to; x++) {
            assertEquals(style, screen.get(x, y).style(), "style at " + x + "," + y);
        }
    }

    @NotNull
    private static List<Integer> recordingListener(@NotNull final TabBar bar, @NotNull final Cmd result) {
        List<Integer> calls = new ArrayList<>();
        bar.onSelectionChange(index -> {
            calls.add(index);
            return result;
        });
        return calls;
    }

    @Test
    void newBarIsEmpty() {
        TabBar bar = new TabBar();

        assertEquals(List.of(), bar.tabs());
        assertEquals(OptionalInt.empty(), bar.selectedIndex());
        assertEquals(OptionalInt.empty(), bar.hoveredIndex());
        assertFalse(bar.isFocused());
        assertFalse(bar.contains(0, 0));
    }

    @Test
    void setTabsSanitizesCopiesAndSelectsFirst() {
        List<String> source = new ArrayList<>(List.of("a\tb", "c\u0007d"));
        TabBar bar = new TabBar();
        bar.setTabs(source);
        source.add("e");

        assertEquals(List.of("a b", "cd"), bar.tabs());
        assertEquals(OptionalInt.of(0), bar.selectedIndex());
        assertThrows(UnsupportedOperationException.class, () -> bar.tabs().add("f"));

        bar.select(1);
        assertEquals("tabs", assertThrows(NullPointerException.class, () -> bar.setTabs(null)).getMessage());
        assertThrows(NullPointerException.class, () -> bar.setTabs(Arrays.asList("x", null)));
        assertEquals(List.of("a b", "cd"), bar.tabs());
        assertEquals(OptionalInt.of(1), bar.selectedIndex());
    }

    @Test
    void setTabsClampsSelectionAndClearsHover() {
        TabBar bar = threeTabs();
        bar.render(new ScreenBuffer(20, 1), new Region(0, 0, 19, 1), THEME);
        bar.select(2);
        bar.handleMouse(move(13, 0));
        assertEquals(OptionalInt.of(2), bar.hoveredIndex());

        bar.setTabs(List.of("A", "B"));

        assertEquals(OptionalInt.of(1), bar.selectedIndex());
        assertEquals(OptionalInt.empty(), bar.hoveredIndex());
        bar.setTabs(List.of());
        assertEquals(OptionalInt.empty(), bar.selectedIndex());
        bar.setTabs(List.of("C"));
        assertEquals(OptionalInt.of(0), bar.selectedIndex());
    }

    @Test
    void leftRightHomeEndMoveAndClamp() {
        TabBar bar = threeTabs();

        assertSame(DispatchResult.consumed(), bar.handleKey(key(SpecialKeyType.LEFT)));
        assertEquals(OptionalInt.of(0), bar.selectedIndex());
        bar.handleKey(key(SpecialKeyType.RIGHT));
        assertEquals(OptionalInt.of(1), bar.selectedIndex());
        bar.handleKey(key(SpecialKeyType.END));
        assertEquals(OptionalInt.of(2), bar.selectedIndex());
        assertSame(DispatchResult.consumed(), bar.handleKey(key(SpecialKeyType.RIGHT)));
        assertEquals(OptionalInt.of(2), bar.selectedIndex());
        bar.handleKey(key(SpecialKeyType.LEFT));
        assertEquals(OptionalInt.of(1), bar.selectedIndex());
        bar.handleKey(key(SpecialKeyType.HOME));
        assertEquals(OptionalInt.of(0), bar.selectedIndex());
    }

    @Test
    void keysOnEmptyBarAreConsumed() {
        TabBar bar = new TabBar();
        List<Integer> calls = recordingListener(bar, Cmd.quit());

        for (SpecialKeyType type : List.of(SpecialKeyType.LEFT, SpecialKeyType.RIGHT, SpecialKeyType.HOME,
                SpecialKeyType.END)) {
            assertSame(DispatchResult.consumed(), bar.handleKey(key(type)), type.name());
        }
        assertEquals(List.of(), calls);
        assertEquals(OptionalInt.empty(), bar.selectedIndex());
    }

    @Test
    void otherKeysAndModifiersAreIgnored() {
        TabBar bar = threeTabs();
        bar.select(1);

        List<KeyEvent> keys = List.of(
                key(SpecialKeyType.TAB),
                new KeyEvent.SpecialKey(SpecialKeyType.TAB, Modifiers.SHIFT),
                key(SpecialKeyType.ENTER),
                key(SpecialKeyType.UP),
                key(SpecialKeyType.DOWN),
                key(SpecialKeyType.PAGE_UP),
                key(SpecialKeyType.PAGE_DOWN),
                key(SpecialKeyType.ESCAPE),
                key(SpecialKeyType.BACKSPACE),
                key(SpecialKeyType.DELETE),
                key(SpecialKeyType.INSERT),
                new KeyEvent.SpecialKey(SpecialKeyType.RIGHT, Modifiers.SHIFT),
                new KeyEvent.SpecialKey(SpecialKeyType.LEFT, Modifiers.CONTROL),
                new KeyEvent.SpecialKey(SpecialKeyType.HOME, Modifiers.ALT),
                new KeyEvent.SpecialKey(SpecialKeyType.END, Modifiers.META),
                new KeyEvent.CharKey('l', Modifiers.NONE),
                new KeyEvent.FunctionKey(2, Modifiers.NONE));
        for (KeyEvent key : keys) {
            assertSame(DispatchResult.ignored(), bar.handleKey(key), key.toString());
        }
        assertEquals(OptionalInt.of(1), bar.selectedIndex());
        assertEquals("key", assertThrows(NullPointerException.class, () -> bar.handleKey(null)).getMessage());
    }

    @Test
    void listenerReceivesIndexOnce() {
        TabBar bar = threeTabs();
        List<Integer> calls = recordingListener(bar, Cmd.quit());

        assertSame(Cmd.quit(), consumedCommand(bar.handleKey(key(SpecialKeyType.END))));
        assertSame(DispatchResult.consumed(), bar.handleKey(key(SpecialKeyType.END)));
        bar.handleKey(key(SpecialKeyType.LEFT));

        assertEquals(List.of(2, 1), calls);
        assertSame(bar, bar.onSelectionChange(index -> Cmd.none()));
        assertEquals("listener",
                assertThrows(NullPointerException.class, () -> bar.onSelectionChange(null)).getMessage());
    }

    @Test
    void listenerReturningNullThrows() {
        TabBar bar = threeTabs();
        bar.onSelectionChange(index -> null);

        assertEquals("onSelectionChange listener returned null", assertThrows(NullPointerException.class,
                () -> bar.handleKey(key(SpecialKeyType.RIGHT))).getMessage());
        assertEquals(OptionalInt.of(1), bar.selectedIndex());

        IllegalStateException failure = new IllegalStateException("boom");
        bar.onSelectionChange(index -> {
            throw failure;
        });
        assertSame(failure, assertThrows(IllegalStateException.class, () -> bar.handleKey(key(SpecialKeyType.END))));
        assertEquals(OptionalInt.of(2), bar.selectedIndex());
    }

    @Test
    void selectDoesNotCallListener() {
        TabBar bar = threeTabs();
        List<Integer> calls = recordingListener(bar, Cmd.quit());

        bar.select(2);
        bar.setTabs(List.of("A"));

        assertEquals(List.of(), calls);
        assertEquals(OptionalInt.of(0), bar.selectedIndex());
        assertEquals("index out of range [0, 1): 1",
                assertThrows(IllegalArgumentException.class, () -> bar.select(1)).getMessage());
        assertEquals("index out of range [0, 1): -1",
                assertThrows(IllegalArgumentException.class, () -> bar.select(-1)).getMessage());
        assertEquals("index out of range [0, 0): 0",
                assertThrows(IllegalArgumentException.class, () -> new TabBar().select(0)).getMessage());
    }

    @Test
    void focusCallbacksToggleFocus() {
        TabBar bar = threeTabs();

        assertSame(Cmd.none(), bar.onFocusGained());
        assertTrue(bar.isFocused());
        assertSame(Cmd.none(), bar.onFocusLost());
        assertFalse(bar.isFocused());
    }

    @Test
    void tabsDrawnWithPaddingAndSeparators() {
        TabBar bar = threeTabs();
        ScreenBuffer screen = marked(22, 3);

        bar.render(screen, new Region(1, 0, 19, 2), THEME);

        assertEquals("x One   Two   Three xx", row(screen, 0));
        assertEquals("x                   xx", row(screen, 1));
        assertEquals("xxxxxxxxxxxxxxxxxxxxxx", row(screen, 2));
        assertRowStyle(screen, 0, 1, 6, UNFOCUSED);
        assertRowStyle(screen, 0, 6, 20, BASE);
        assertRowStyle(screen, 1, 1, 20, BASE);
        assertEquals(MARK, screen.get(20, 0).style());

        assertTrue(bar.handleMouse(press(6, 0)).isConsumed());
        assertEquals(OptionalInt.of(0), bar.selectedIndex());
        bar.handleMouse(press(7, 0));
        assertEquals(OptionalInt.of(1), bar.selectedIndex());
        bar.handleMouse(press(11, 0));
        assertEquals(OptionalInt.of(1), bar.selectedIndex());
        bar.handleMouse(press(12, 0));
        assertEquals(OptionalInt.of(1), bar.selectedIndex());
        bar.handleMouse(press(13, 0));
        assertEquals(OptionalInt.of(2), bar.selectedIndex());
        bar.handleMouse(press(1, 0));
        assertEquals(OptionalInt.of(0), bar.selectedIndex());
        bar.handleMouse(press(19, 0));
        assertEquals(OptionalInt.of(2), bar.selectedIndex());
    }

    @Test
    void selectedStyleDependsOnFocus() {
        TabBar bar = threeTabs();
        bar.select(1);
        ScreenBuffer screen = new ScreenBuffer(19, 1);

        bar.render(screen, new Region(0, 0, 19, 1), THEME);
        assertRowStyle(screen, 0, 0, 6, BASE);
        assertRowStyle(screen, 0, 6, 11, UNFOCUSED);
        assertRowStyle(screen, 0, 11, 19, BASE);

        bar.onFocusGained();
        bar.render(screen, new Region(0, 0, 19, 1), THEME);
        assertRowStyle(screen, 0, 6, 11, FOCUSED);
        assertEquals(BASE, screen.get(11, 0).style());
    }

    // Guards the observable contract only: a cell outside the region never takes a widget style. The
    // selected tab fills the whole region, so both cut edges border the highlight.
    @Test
    void wideCharactersCutAtBothRegionEdgesKeepTheirOwnStyle() {
        TabBar bar = bar("One");
        bar.onFocusGained();
        ScreenBuffer screen = new ScreenBuffer(9, 1);
        screen.putString(1, 0, "\u6F22", MARK);
        screen.putString(6, 0, "\u6F22", MARK);

        bar.render(screen, new Region(2, 0, 5, 1), THEME);

        assertEquals(" ", screen.get(1, 0).symbol());
        assertEquals(MARK, screen.get(1, 0).style());
        assertEquals(" ", screen.get(7, 0).symbol());
        assertFalse(screen.get(7, 0).isContinuation());
        assertEquals(MARK, screen.get(7, 0).style());
        assertEquals(Style.DEFAULT, screen.get(0, 0).style());
        assertEquals(Style.DEFAULT, screen.get(8, 0).style());
        assertEquals(" One ", row(screen, 0).substring(2, 7));
        assertRowStyle(screen, 0, 2, 7, FOCUSED);
    }

    @Test
    void hoveredTabIsUnderlined() {
        TabBar bar = threeTabs();
        ScreenBuffer screen = new ScreenBuffer(19, 1);
        bar.render(screen, new Region(0, 0, 19, 1), THEME);

        bar.handleMouse(move(8, 0));
        bar.render(screen, new Region(0, 0, 19, 1), THEME);
        assertRowStyle(screen, 0, 0, 5, UNFOCUSED);
        assertEquals(BASE, screen.get(5, 0).style());
        assertRowStyle(screen, 0, 6, 11, BASE.withUnderline(true));
        assertRowStyle(screen, 0, 11, 19, BASE);

        bar.handleMouse(move(0, 0));
        bar.render(screen, new Region(0, 0, 19, 1), THEME);
        assertRowStyle(screen, 0, 0, 5, UNFOCUSED.withUnderline(true));
        assertRowStyle(screen, 0, 6, 11, BASE);
    }

    @Test
    void overflowScrollsToSelectedTab() {
        TabBar bar = threeTabs();
        bar.select(2);
        ScreenBuffer screen = new ScreenBuffer(12, 1);

        bar.render(screen, new Region(0, 0, 12, 1), THEME);
        assertEquals(" Three      ", row(screen, 0));
        assertRowStyle(screen, 0, 0, 7, UNFOCUSED);
        assertRowStyle(screen, 0, 7, 12, BASE);
        bar.handleMouse(move(3, 0));
        assertEquals(OptionalInt.of(2), bar.hoveredIndex());
        bar.handleMouse(move(8, 0));
        assertEquals(OptionalInt.empty(), bar.hoveredIndex());

        bar.select(0);
        bar.render(screen, new Region(0, 0, 12, 1), THEME);
        assertEquals(" One   Two  ", row(screen, 0));
        bar.handleMouse(move(11, 0));
        assertEquals(OptionalInt.empty(), bar.hoveredIndex());
        bar.handleMouse(move(10, 0));
        assertEquals(OptionalInt.of(1), bar.hoveredIndex());

        bar.select(1);
        bar.render(screen, new Region(0, 0, 12, 1), THEME);
        assertEquals(" One   Two  ", row(screen, 0));
        bar.select(2);
        bar.render(screen, new Region(0, 0, 12, 1), THEME);
        assertEquals(" Three      ", row(screen, 0));
        bar.select(1);
        bar.render(screen, new Region(0, 0, 12, 1), THEME);
        assertEquals(" Two   Three", row(screen, 0));
    }

    @Test
    void renderRecomputesHoveredTabWhenOverflowScrollMovesItUnderThePointer() {
        TabBar bar = bar("AAA", "BBB", "CCC", "DDD");
        bar.select(2);
        ScreenBuffer screen = new ScreenBuffer(11, 1);

        bar.render(screen, new Region(0, 0, 11, 1), THEME);
        assertEquals(" BBB   CCC ", row(screen, 0));
        bar.handleMouse(move(8, 0));
        assertEquals(OptionalInt.of(2), bar.hoveredIndex(), "column 8 is over CCC before the scroll");

        // the key moves the selection and the next render scrolls the tabs; the pointer never moves
        bar.handleKey(key(SpecialKeyType.RIGHT));
        bar.render(screen, new Region(0, 0, 11, 1), THEME);
        assertEquals(" CCC   DDD ", row(screen, 0));

        assertEquals(OptionalInt.of(3), bar.hoveredIndex(), "column 8 is now over DDD after the scroll");
        assertRowStyle(screen, 0, 6, 11, UNFOCUSED.withUnderline(true));
        assertRowStyle(screen, 0, 0, 5, BASE);
    }

    @Test
    void overflowPullsLeftWhenWider() {
        TabBar bar = threeTabs();
        bar.select(2);
        ScreenBuffer screen = new ScreenBuffer(40, 1);
        bar.render(screen, new Region(0, 0, 12, 1), THEME);
        assertEquals(" Three      ", row(screen, 0).substring(0, 12));

        bar.render(screen, new Region(0, 0, 40, 1), THEME);

        assertEquals(" One   Two   Three ", row(screen, 0).substring(0, 19));
        bar.handleMouse(press(1, 0));
        assertEquals(OptionalInt.of(0), bar.selectedIndex());
    }

    @Test
    void lastTabTruncatedAndClickable() {
        TabBar bar = threeTabs();
        List<Integer> calls = recordingListener(bar, Cmd.quit());
        ScreenBuffer screen = marked(15, 1);

        bar.render(screen, new Region(0, 0, 14, 1), THEME);

        assertEquals(" One   Two   Tx", row(screen, 0));
        assertEquals(BASE, screen.get(12, 0).style());
        assertEquals(BASE, screen.get(13, 0).style());
        assertEquals(MARK, screen.get(14, 0).style());

        assertSame(Cmd.quit(), consumedCommand(bar.handleMouse(press(13, 0))));
        assertEquals(OptionalInt.of(2), bar.selectedIndex());
        bar.select(0);
        bar.render(screen, new Region(0, 0, 14, 1), THEME);
        assertEquals(" One   Two   Tx", row(screen, 0));
        assertSame(Cmd.quit(), consumedCommand(bar.handleMouse(press(12, 0))));
        assertSame(DispatchResult.consumed(), bar.handleMouse(press(14, 0)));
        assertSame(DispatchResult.ignored(), bar.handleMouse(press(14, 0)));
        assertEquals(List.of(2, 2), calls);
    }

    @Test
    void titleWiderThanRegionIsTruncated() {
        TabBar bar = bar("abcdefghijklmnopqrstuvwxyz0123", "next");
        ScreenBuffer screen = marked(13, 1);

        bar.render(screen, new Region(2, 0, 10, 1), THEME);

        assertEquals("xx abcdefghix", row(screen, 0));
        assertRowStyle(screen, 0, 2, 12, UNFOCUSED);
        assertEquals(MARK, screen.get(12, 0).style());
        bar.handleMouse(move(11, 0));
        assertEquals(OptionalInt.of(0), bar.hoveredIndex());
        assertSame(DispatchResult.consumed(), bar.handleMouse(move(12, 0)));
        assertEquals(OptionalInt.empty(), bar.hoveredIndex());
        assertSame(DispatchResult.ignored(), bar.handleMouse(move(1, 0)));
    }

    @Test
    void emptyRegionDrawsNothing() {
        TabBar bar = threeTabs();
        ScreenBuffer screen = marked(10, 3);
        Frame before = screen.toFrame();

        bar.render(screen, new Region(1, 1, 0, 1), THEME);
        bar.render(screen, new Region(1, 1, 5, 0), THEME);

        assertEquals(before, screen.toFrame());
        assertFalse(bar.contains(1, 1));
        assertSame(DispatchResult.ignored(), bar.handleMouse(press(1, 1)));

        TabBar empty = new TabBar();
        empty.render(screen, new Region(1, 1, 5, 2), THEME);
        assertEquals("x     xxxx", row(screen, 1));
        assertEquals("x     xxxx", row(screen, 2));
        assertRowStyle(screen, 1, 1, 6, BASE);
    }

    @Test
    void renderingIntoEmptyRegionClearsStaleHover() {
        TabBar bar = threeTabs();
        ScreenBuffer screen = new ScreenBuffer(20, 1);
        bar.render(screen, new Region(0, 0, 19, 1), THEME);
        bar.handleMouse(move(8, 0));
        assertEquals(OptionalInt.of(1), bar.hoveredIndex());

        bar.render(screen, new Region(0, 0, 0, 1), THEME);

        assertEquals(OptionalInt.empty(), bar.hoveredIndex());
        assertFalse(bar.contains(8, 0));
        assertSame(DispatchResult.ignored(), bar.handleMouse(move(50, 50)));
    }

    @Test
    void renderRejectsNullsInOrder() {
        TabBar bar = threeTabs();
        ScreenBuffer screen = new ScreenBuffer(5, 1);
        Region region = new Region(0, 0, 5, 1);

        assertEquals("screen", assertThrows(NullPointerException.class,
                () -> bar.render(null, null, null)).getMessage());
        assertEquals("region", assertThrows(NullPointerException.class,
                () -> bar.render(screen, null, null)).getMessage());
        assertEquals("theme", assertThrows(NullPointerException.class,
                () -> bar.render(screen, region, null)).getMessage());
    }

    @Test
    void renderLeavesCursorUntouched() {
        TabBar bar = threeTabs();
        bar.onFocusGained();
        ScreenBuffer screen = new ScreenBuffer(20, 2);
        screen.setCursor(new Position(19, 1));

        bar.render(screen, new Region(0, 0, 20, 2), THEME);
        assertEquals(Optional.of(new Position(19, 1)), screen.cursor());

        ScreenBuffer hidden = new ScreenBuffer(20, 2);
        bar.render(hidden, new Region(0, 0, 20, 2), THEME);
        assertEquals(Optional.empty(), hidden.cursor());
    }

    @Test
    void renderTwiceGivesEqualFrames() {
        TabBar bar = threeTabs();
        bar.select(2);
        ScreenBuffer first = new ScreenBuffer(12, 1);
        ScreenBuffer second = new ScreenBuffer(12, 1);

        bar.render(first, new Region(0, 0, 12, 1), THEME);
        bar.render(second, new Region(0, 0, 12, 1), THEME);

        assertEquals(first.toFrame(), second.toFrame());
    }

    @Test
    void clickSelectsTab() {
        TabBar bar = threeTabs();
        List<Integer> calls = recordingListener(bar, Cmd.quit());
        bar.render(new ScreenBuffer(30, 5), new Region(3, 2, 19, 1), THEME);

        assertSame(Cmd.quit(), consumedCommand(bar.handleMouse(press(10, 2))));

        assertEquals(OptionalInt.of(1), bar.selectedIndex());
        assertEquals(OptionalInt.of(1), bar.hoveredIndex());
        assertEquals(List.of(1), calls);
        assertSame(DispatchResult.consumed(), bar.handleMouse(press(10, 2)));
        assertEquals(List.of(1), calls);
        assertEquals("event", assertThrows(NullPointerException.class, () -> bar.handleMouse(null)).getMessage());
    }

    @Test
    void moveUpdatesHoveredTab() {
        TabBar bar = threeTabs();
        List<Integer> calls = recordingListener(bar, Cmd.quit());
        bar.render(new ScreenBuffer(20, 1), new Region(0, 0, 19, 1), THEME);

        assertSame(DispatchResult.consumed(), bar.handleMouse(move(2, 0)));
        assertEquals(OptionalInt.of(0), bar.hoveredIndex());
        assertSame(DispatchResult.consumed(), bar.handleMouse(move(14, 0)));
        assertEquals(OptionalInt.of(2), bar.hoveredIndex());
        assertSame(DispatchResult.consumed(), bar.handleMouse(
                mouse(MouseEvent.Action.DRAG, MouseEvent.Button.LEFT, 7, 0)));
        assertEquals(OptionalInt.of(1), bar.hoveredIndex());
        bar.handleMouse(mouse(MouseEvent.Action.SCROLL_DOWN, MouseEvent.Button.NONE, 3, 0));
        assertEquals(OptionalInt.of(0), bar.hoveredIndex());
        bar.handleMouse(mouse(MouseEvent.Action.RELEASE, MouseEvent.Button.NONE, 16, 0));
        assertEquals(OptionalInt.of(2), bar.hoveredIndex());

        assertEquals(OptionalInt.of(0), bar.selectedIndex());
        assertEquals(List.of(), calls);
    }

    @Test
    void separatorIsNotATabButConsumed() {
        TabBar bar = threeTabs();
        TabBar twoRows = threeTabs();
        bar.render(new ScreenBuffer(20, 2), new Region(0, 0, 19, 1), THEME);
        twoRows.render(new ScreenBuffer(20, 2), new Region(0, 0, 19, 2), THEME);

        bar.handleMouse(move(7, 0));
        assertEquals(OptionalInt.of(1), bar.hoveredIndex());
        assertSame(DispatchResult.consumed(), bar.handleMouse(move(11, 0)));
        assertEquals(OptionalInt.empty(), bar.hoveredIndex());
        assertSame(DispatchResult.consumed(), bar.handleMouse(move(5, 0)));
        assertSame(DispatchResult.consumed(), bar.handleMouse(press(5, 0)));
        assertEquals(OptionalInt.of(0), bar.selectedIndex());

        assertSame(DispatchResult.consumed(), twoRows.handleMouse(press(2, 1)));
        assertEquals(OptionalInt.empty(), twoRows.hoveredIndex());
        assertEquals(OptionalInt.of(0), twoRows.selectedIndex());
    }

    @Test
    void leavingRegionClearsHoverOnce() {
        TabBar bar = threeTabs();
        bar.render(new ScreenBuffer(20, 3), new Region(0, 0, 19, 1), THEME);
        bar.handleMouse(move(2, 0));

        assertSame(DispatchResult.consumed(), bar.handleMouse(move(2, 1)));
        assertEquals(OptionalInt.empty(), bar.hoveredIndex());
        assertSame(DispatchResult.ignored(), bar.handleMouse(move(2, 2)));
        assertSame(DispatchResult.ignored(), bar.handleMouse(move(19, 0)));
        assertSame(DispatchResult.ignored(), bar.handleMouse(press(19, 0)));
    }

    @Test
    void routingOnContainsReachesWidgetBelowEvenWhenEndingHoverConsumesTheBar() {
        TabBar bar = threeTabs();
        ScreenBuffer screen = new ScreenBuffer(20, 6);
        bar.render(screen, new Region(0, 0, 19, 1), THEME);
        ListWidget<String> list = new ListWidget<>(Function.identity());
        list.setItems(List.of("a", "b", "c"));
        list.render(screen, new Region(0, 1, 19, 5), THEME);

        // a press on a tab sets the hover; no motion event follows before the next press
        bar.handleMouse(press(2, 0));

        MouseEvent pressOnList = press(2, 2);
        DispatchResult onBar = bar.handleMouse(pressOnList);
        assertSame(DispatchResult.consumed(), onBar, "the bar consumes the event because it ends the hover");
        DispatchResult result = bar.contains(pressOnList.x(), pressOnList.y()) ? onBar : list.handleMouse(pressOnList);

        assertTrue(result.isConsumed());
        assertEquals(OptionalInt.of(1), list.selectedIndex(), "the click must still reach the list below the bar");
    }

    @Test
    void mouseIgnoredBeforeRenderAndAfterSetTabs() {
        TabBar bar = threeTabs();
        assertSame(DispatchResult.ignored(), bar.handleMouse(press(2, 0)));
        assertSame(DispatchResult.ignored(), bar.handleMouse(move(2, 0)));

        ScreenBuffer screen = new ScreenBuffer(20, 1);
        bar.render(screen, new Region(0, 0, 19, 1), THEME);
        bar.setTabs(List.of("Alpha", "Beta"));
        assertSame(DispatchResult.ignored(), bar.handleMouse(press(8, 0)));
        assertEquals(OptionalInt.of(0), bar.selectedIndex());
        assertEquals(OptionalInt.empty(), bar.hoveredIndex());

        bar.render(screen, new Region(0, 0, 19, 1), THEME);
        assertTrue(bar.handleMouse(press(8, 0)).isConsumed());
        assertEquals(OptionalInt.of(1), bar.selectedIndex());
    }

    @Test
    void rightClickUpdatesHoverOnly() {
        TabBar bar = threeTabs();
        List<Integer> calls = recordingListener(bar, Cmd.quit());
        bar.render(new ScreenBuffer(20, 1), new Region(0, 0, 19, 1), THEME);

        assertSame(DispatchResult.consumed(), bar.handleMouse(
                mouse(MouseEvent.Action.PRESS, MouseEvent.Button.RIGHT, 8, 0)));
        assertSame(DispatchResult.consumed(), bar.handleMouse(
                mouse(MouseEvent.Action.PRESS, MouseEvent.Button.MIDDLE, 8, 0)));

        assertEquals(OptionalInt.of(1), bar.hoveredIndex());
        assertEquals(OptionalInt.of(0), bar.selectedIndex());
        assertEquals(List.of(), calls);
    }

    @Test
    void containsUsesRenderedRegion() {
        TabBar bar = threeTabs();
        assertFalse(bar.contains(0, 0));

        bar.render(new ScreenBuffer(30, 5), new Region(2, 1, 10, 2), THEME);
        assertTrue(bar.contains(2, 1));
        assertTrue(bar.contains(11, 2));
        assertFalse(bar.contains(12, 1));
        assertFalse(bar.contains(1, 1));
        assertFalse(bar.contains(2, 3));
        assertFalse(bar.contains(-1, -1));

        bar.setTabs(List.of("A"));
        assertFalse(bar.contains(2, 1));
    }

    @Test
    void onHoverEnterChangesNothing() {
        TabBar bar = threeTabs();
        bar.render(new ScreenBuffer(20, 1), new Region(0, 0, 19, 1), THEME);
        bar.handleMouse(move(8, 0));

        assertSame(Cmd.none(), bar.onHoverEnter());

        assertEquals(OptionalInt.of(1), bar.hoveredIndex());
        assertEquals(OptionalInt.of(0), bar.selectedIndex());
    }

    @Test
    void onHoverExitClearsHover() {
        TabBar bar = threeTabs();
        bar.render(new ScreenBuffer(20, 1), new Region(0, 0, 19, 1), THEME);
        bar.handleMouse(move(8, 0));

        assertSame(Cmd.none(), bar.onHoverExit());

        assertEquals(OptionalInt.empty(), bar.hoveredIndex());
        assertSame(Cmd.none(), bar.onHoverExit());
    }

    @Test
    void onClickSelectsTabAndReturnsListenerCommand() {
        TabBar bar = threeTabs();
        List<Integer> calls = recordingListener(bar, Cmd.quit());
        bar.render(new ScreenBuffer(20, 1), new Region(0, 0, 19, 1), THEME);

        assertSame(Cmd.quit(), bar.onClick(press(15, 0)));
        assertEquals(OptionalInt.of(2), bar.selectedIndex());
        assertEquals(OptionalInt.of(2), bar.hoveredIndex());
        assertSame(Cmd.none(), bar.onClick(press(15, 0)));
        assertSame(Cmd.none(), bar.onClick(press(5, 0)));
        assertSame(Cmd.none(), bar.onClick(press(5, 4)));
        assertEquals(List.of(2), calls);
        assertEquals("event", assertThrows(NullPointerException.class, () -> bar.onClick(null)).getMessage());
    }

    @Test
    void worksWithHoverTracker() {
        TabBar bar = threeTabs();
        List<Integer> calls = recordingListener(bar, Cmd.quit());
        HoverTracker tracker = new HoverTracker();
        tracker.register(bar);
        bar.render(new ScreenBuffer(20, 3), new Region(0, 0, 19, 1), THEME);

        assertTrue(tracker.handle(move(8, 0)).isConsumed());
        assertEquals(Optional.of((Hoverable) bar), tracker.hovered());
        assertEquals(OptionalInt.empty(), bar.hoveredIndex());

        DispatchResult clicked = tracker.handle(press(8, 0));
        assertTrue(clicked.isConsumed());
        assertEquals(OptionalInt.of(1), bar.selectedIndex());
        assertEquals(OptionalInt.of(1), bar.hoveredIndex());
        assertEquals(List.of(1), calls);

        assertTrue(tracker.handle(move(8, 2)).isConsumed());
        assertEquals(OptionalInt.empty(), bar.hoveredIndex());
        assertEquals(Optional.empty(), tracker.hovered());
    }

    @Test
    void trackerAndHandleMouseSelectOnce() {
        TabBar bar = threeTabs();
        List<Integer> calls = recordingListener(bar, Cmd.quit());
        HoverTracker tracker = new HoverTracker();
        tracker.register(bar);
        bar.render(new ScreenBuffer(20, 1), new Region(0, 0, 19, 1), THEME);

        DispatchResult tracked = tracker.handle(press(14, 0));
        DispatchResult direct = bar.handleMouse(press(14, 0));

        assertTrue(tracked.isConsumed());
        assertSame(DispatchResult.consumed(), direct);
        assertEquals(List.of(2), calls);

        DispatchResult directFirst = bar.handleMouse(press(2, 0));
        DispatchResult trackedSecond = tracker.handle(press(2, 0));
        assertSame(Cmd.quit(), consumedCommand(directFirst));
        assertTrue(trackedSecond.isConsumed());
        assertEquals(List.of(2, 0), calls);
    }

    @Test
    void listenerChangingTrackerThrows() {
        TabBar bar = threeTabs();
        HoverTracker tracker = new HoverTracker();
        tracker.register(bar);
        bar.onSelectionChange(index -> {
            tracker.register(new TabBar());
            return Cmd.none();
        });
        bar.render(new ScreenBuffer(20, 1), new Region(0, 0, 19, 1), THEME);

        assertThrows(IllegalStateException.class, () -> tracker.handle(press(8, 0)));

        assertEquals(OptionalInt.of(1), bar.selectedIndex());
        assertEquals(1, tracker.targets().size());
    }
}

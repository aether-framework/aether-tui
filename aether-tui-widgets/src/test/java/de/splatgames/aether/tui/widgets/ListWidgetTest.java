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
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Focusable;
import de.splatgames.aether.tui.view.Region;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Covers selection, keys, listeners, mouse handling and rendering of {@link ListWidget}. Non-ASCII
 * text is written as escapes so that every test input is visible in the source.
 */
class ListWidgetTest {

    private static final String HAN = "\u6F22";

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
    private static KeyEvent key(@NotNull final SpecialKeyType type, @NotNull final Modifiers modifiers) {
        return new KeyEvent.SpecialKey(type, modifiers);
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
    private static ListWidget<String> list(@NotNull final String... items) {
        ListWidget<String> list = new ListWidget<>(Function.identity());
        list.setItems(List.of(items));
        return list;
    }

    @NotNull
    private static ListWidget<String> numbered(final int count) {
        List<String> items = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            items.add("item" + index);
        }
        ListWidget<String> list = new ListWidget<>(Function.identity());
        list.setItems(items);
        return list;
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

    @Test
    void newListIsEmptyWithoutSelection() {
        ListWidget<String> list = new ListWidget<>(Function.identity());

        assertEquals(List.of(), list.items());
        assertEquals(OptionalInt.empty(), list.selectedIndex());
        assertEquals(Optional.empty(), list.selectedItem());
        assertEquals(0, list.scrollOffset());
        assertFalse(list.isFocused());
    }

    @Test
    void constructorRejectsNullLabel() {
        assertEquals("label", assertThrows(NullPointerException.class, () -> new ListWidget<String>(null))
                .getMessage());
    }

    @Test
    void setItemsSelectsFirst() {
        ListWidget<String> list = list("a", "b");

        assertEquals(List.of("a", "b"), list.items());
        assertEquals(OptionalInt.of(0), list.selectedIndex());
        assertEquals(Optional.of("a"), list.selectedItem());
    }

    @Test
    void setItemsClampsSelection() {
        ListWidget<String> list = list("a", "b", "c", "d", "e");
        list.select(4);

        list.setItems(List.of("x", "y", "z"));
        assertEquals(OptionalInt.of(2), list.selectedIndex());
        assertEquals(Optional.of("z"), list.selectedItem());

        list.select(1);
        list.setItems(List.of("p", "q", "r", "s"));
        assertEquals(OptionalInt.of(1), list.selectedIndex());
    }

    @Test
    void setItemsToEmptyClearsSelection() {
        ListWidget<String> list = list("a", "b");
        list.select(1);

        list.setItems(List.of());
        assertEquals(OptionalInt.empty(), list.selectedIndex());
        assertEquals(Optional.empty(), list.selectedItem());

        list.setItems(List.of("c", "d"));
        assertEquals(OptionalInt.of(0), list.selectedIndex());
    }

    @Test
    void setItemsCopiesAndRejectsNull() {
        List<String> source = new ArrayList<>(List.of("a", "b"));
        ListWidget<String> list = new ListWidget<>(Function.identity());
        list.setItems(source);
        source.add("c");
        assertEquals(List.of("a", "b"), list.items());

        list.select(1);
        assertEquals("items", assertThrows(NullPointerException.class, () -> list.setItems(null)).getMessage());
        assertThrows(NullPointerException.class, () -> list.setItems(Arrays.asList("x", null)));
        assertEquals(List.of("a", "b"), list.items());
        assertEquals(OptionalInt.of(1), list.selectedIndex());
    }

    @Test
    void itemsIsUnmodifiable() {
        ListWidget<String> list = list("a");

        assertThrows(UnsupportedOperationException.class, () -> list.items().add("b"));
    }

    @Test
    void selectRejectsOutOfRange() {
        ListWidget<String> empty = new ListWidget<>(Function.identity());
        assertEquals("index out of range [0, 0): 0",
                assertThrows(IllegalArgumentException.class, () -> empty.select(0)).getMessage());

        ListWidget<String> list = list("a", "b", "c");
        list.select(1);
        assertEquals("index out of range [0, 3): 3",
                assertThrows(IllegalArgumentException.class, () -> list.select(3)).getMessage());
        assertEquals("index out of range [0, 3): -1",
                assertThrows(IllegalArgumentException.class, () -> list.select(-1)).getMessage());
        assertEquals(OptionalInt.of(1), list.selectedIndex());
    }

    @Test
    void selectAndSettersDoNotCallListener() {
        AtomicInteger calls = new AtomicInteger();
        ListWidget<String> list = new ListWidget<String>(Function.identity())
                .onSelectionChange(item -> {
                    calls.incrementAndGet();
                    return Cmd.none();
                })
                .onSubmit(item -> {
                    calls.incrementAndGet();
                    return Cmd.none();
                });

        list.setItems(List.of("a", "b", "c"));
        list.select(2);
        list.setItems(List.of("a"));
        list.setItems(List.of());

        assertEquals(0, calls.get());
    }

    @Test
    void focusCallbacksToggleFocusAndReturnNone() {
        ListWidget<String> list = list("a");

        assertSame(Cmd.none(), list.onFocusGained());
        assertTrue(list.isFocused());
        assertSame(Cmd.none(), list.onFocusGained());
        assertTrue(list.isFocused());
        assertSame(Cmd.none(), list.onFocusLost());
        assertFalse(list.isFocused());
        assertSame(Cmd.none(), list.onFocusLost());
        assertFalse(list.isFocused());
    }

    @Test
    void listenerRegistrationRejectsNullAndReturnsThis() {
        ListWidget<String> list = list("a");

        assertSame(list, list.onSelectionChange(item -> Cmd.none()));
        assertSame(list, list.onSubmit(item -> Cmd.none()));
        assertEquals("listener",
                assertThrows(NullPointerException.class, () -> list.onSelectionChange(null)).getMessage());
        assertEquals("listener", assertThrows(NullPointerException.class, () -> list.onSubmit(null)).getMessage());
    }

    @Test
    void downUpMoveAndClamp() {
        ListWidget<String> list = list("a", "b", "c");

        assertSame(DispatchResult.consumed(), list.handleKey(key(SpecialKeyType.DOWN)));
        assertEquals(OptionalInt.of(1), list.selectedIndex());
        list.handleKey(key(SpecialKeyType.DOWN));
        assertSame(DispatchResult.consumed(), list.handleKey(key(SpecialKeyType.DOWN)));
        assertEquals(OptionalInt.of(2), list.selectedIndex());
        list.handleKey(key(SpecialKeyType.UP));
        list.handleKey(key(SpecialKeyType.UP));
        assertSame(DispatchResult.consumed(), list.handleKey(key(SpecialKeyType.UP)));
        assertEquals(OptionalInt.of(0), list.selectedIndex());
    }

    @Test
    void homeEndPageUpPageDown() {
        ListWidget<String> list = numbered(20);
        list.render(new ScreenBuffer(10, 10), new Region(0, 0, 10, 5), THEME);

        list.handleKey(key(SpecialKeyType.PAGE_DOWN));
        assertEquals(OptionalInt.of(5), list.selectedIndex());
        list.handleKey(key(SpecialKeyType.PAGE_DOWN));
        assertEquals(OptionalInt.of(10), list.selectedIndex());
        list.handleKey(key(SpecialKeyType.PAGE_UP));
        assertEquals(OptionalInt.of(5), list.selectedIndex());
        list.handleKey(key(SpecialKeyType.END));
        assertEquals(OptionalInt.of(19), list.selectedIndex());
        assertTrue(list.handleKey(key(SpecialKeyType.PAGE_DOWN)).isConsumed());
        assertEquals(OptionalInt.of(19), list.selectedIndex());
        list.handleKey(key(SpecialKeyType.PAGE_UP));
        assertEquals(OptionalInt.of(14), list.selectedIndex());
        list.handleKey(key(SpecialKeyType.HOME));
        assertEquals(OptionalInt.of(0), list.selectedIndex());
        list.select(3);
        list.handleKey(key(SpecialKeyType.PAGE_UP));
        assertEquals(OptionalInt.of(0), list.selectedIndex());
    }

    @Test
    void pageDownBeforeRenderMovesOne() {
        ListWidget<String> list = numbered(20);

        list.handleKey(key(SpecialKeyType.PAGE_DOWN));
        assertEquals(OptionalInt.of(1), list.selectedIndex());

        list.render(new ScreenBuffer(10, 10), new Region(0, 0, 10, 0), THEME);
        list.handleKey(key(SpecialKeyType.PAGE_DOWN));
        assertEquals(OptionalInt.of(2), list.selectedIndex());
    }

    @Test
    void navigationOnEmptyListIsConsumed() {
        AtomicInteger calls = new AtomicInteger();
        ListWidget<String> list = new ListWidget<String>(Function.identity()).onSelectionChange(item -> {
            calls.incrementAndGet();
            return Cmd.none();
        });

        for (SpecialKeyType type : List.of(SpecialKeyType.UP, SpecialKeyType.DOWN, SpecialKeyType.HOME,
                SpecialKeyType.END, SpecialKeyType.PAGE_UP, SpecialKeyType.PAGE_DOWN)) {
            assertSame(DispatchResult.consumed(), list.handleKey(key(type)), type.name());
        }
        assertEquals(0, calls.get());
        assertEquals(OptionalInt.empty(), list.selectedIndex());
    }

    @Test
    void enterCallsSubmitWithSelectedItem() {
        List<String> submitted = new ArrayList<>();
        ListWidget<String> list = list("a", "b");
        list.select(1);
        list.onSubmit(item -> {
            submitted.add(item);
            return Cmd.quit();
        });

        DispatchResult result = list.handleKey(key(SpecialKeyType.ENTER));

        assertSame(Cmd.quit(), consumedCommand(result));
        assertEquals(List.of("b"), submitted);
    }

    @Test
    void enterWithoutListenerOrItemsIsIgnored() {
        assertSame(DispatchResult.ignored(), list("a").handleKey(key(SpecialKeyType.ENTER)));

        AtomicInteger calls = new AtomicInteger();
        ListWidget<String> empty = new ListWidget<String>(Function.identity()).onSubmit(item -> {
            calls.incrementAndGet();
            return Cmd.none();
        });
        assertSame(DispatchResult.ignored(), empty.handleKey(key(SpecialKeyType.ENTER)));
        assertEquals(0, calls.get());
    }

    @Test
    void modifiedNavigationTabAndCharactersAreIgnored() {
        ListWidget<String> list = list("a", "b", "c");
        list.onSubmit(item -> Cmd.quit());
        list.select(1);

        List<KeyEvent> keys = List.of(
                key(SpecialKeyType.DOWN, Modifiers.SHIFT),
                key(SpecialKeyType.HOME, Modifiers.CONTROL),
                key(SpecialKeyType.UP, Modifiers.ALT),
                key(SpecialKeyType.PAGE_DOWN, Modifiers.META),
                key(SpecialKeyType.ENTER, Modifiers.SHIFT),
                key(SpecialKeyType.TAB),
                key(SpecialKeyType.TAB, Modifiers.SHIFT),
                key(SpecialKeyType.LEFT),
                key(SpecialKeyType.RIGHT),
                key(SpecialKeyType.ESCAPE),
                key(SpecialKeyType.BACKSPACE),
                key(SpecialKeyType.DELETE),
                key(SpecialKeyType.INSERT),
                new KeyEvent.CharKey('j', Modifiers.NONE),
                new KeyEvent.CharKey(' ', Modifiers.NONE),
                new KeyEvent.FunctionKey(1, Modifiers.NONE));
        for (KeyEvent key : keys) {
            assertSame(DispatchResult.ignored(), list.handleKey(key), key.toString());
        }
        assertEquals(OptionalInt.of(1), list.selectedIndex());
        assertEquals("key", assertThrows(NullPointerException.class, () -> list.handleKey(null)).getMessage());
    }

    @Test
    void selectionListenerCalledOnceWithNewItem() {
        List<String> changes = new ArrayList<>();
        ListWidget<String> list = list("a", "b", "c");
        list.onSelectionChange(item -> {
            changes.add(item + "@" + list.selectedIndex().orElseThrow());
            return Cmd.quit();
        });

        DispatchResult result = list.handleKey(key(SpecialKeyType.END));

        assertSame(Cmd.quit(), consumedCommand(result));
        assertEquals(List.of("c@2"), changes);
    }

    @Test
    void noListenerCallWhenSelectionDoesNotMove() {
        AtomicInteger calls = new AtomicInteger();
        ListWidget<String> list = list("a", "b");
        list.onSelectionChange(item -> {
            calls.incrementAndGet();
            return Cmd.quit();
        });

        assertSame(DispatchResult.consumed(), list.handleKey(key(SpecialKeyType.UP)));
        assertSame(DispatchResult.consumed(), list.handleKey(key(SpecialKeyType.HOME)));
        assertSame(DispatchResult.consumed(), list.handleKey(key(SpecialKeyType.PAGE_UP)));
        assertEquals(0, calls.get());
    }

    @Test
    void listenerReturningNullThrowsAfterMove() {
        ListWidget<String> list = list("a", "b");
        list.onSelectionChange(item -> null);

        NullPointerException e = assertThrows(NullPointerException.class,
                () -> list.handleKey(key(SpecialKeyType.DOWN)));

        assertEquals("onSelectionChange listener returned null", e.getMessage());
        assertEquals(OptionalInt.of(1), list.selectedIndex());

        list.onSubmit(item -> null);
        assertEquals("onSubmit listener returned null", assertThrows(NullPointerException.class,
                () -> list.handleKey(key(SpecialKeyType.ENTER))).getMessage());
    }

    @Test
    void listenerExceptionPropagatesAfterMove() {
        ListWidget<String> list = list("a", "b");
        IllegalStateException failure = new IllegalStateException("boom");
        list.onSelectionChange(item -> {
            throw failure;
        });

        assertSame(failure, assertThrows(IllegalStateException.class, () -> list.handleKey(key(SpecialKeyType.END))));
        assertEquals(OptionalInt.of(1), list.selectedIndex());
    }

    @Test
    void listenerMayReplaceItems() {
        ListWidget<String> list = list("a", "b");
        list.onSelectionChange(item -> {
            list.setItems(List.of());
            return Cmd.quit();
        });

        DispatchResult result = list.handleKey(key(SpecialKeyType.DOWN));

        assertSame(Cmd.quit(), consumedCommand(result));
        assertEquals(OptionalInt.empty(), list.selectedIndex());
        assertEquals(List.of(), list.items());
    }

    @Test
    void secondListenerReplacesFirst() {
        List<String> calls = new ArrayList<>();
        ListWidget<String> list = list("a", "b", "c");
        list.onSelectionChange(item -> {
            calls.add("first " + item);
            return Cmd.none();
        });
        list.onSelectionChange(item -> {
            calls.add("second " + item);
            return Cmd.none();
        });
        list.onSubmit(item -> {
            calls.add("submit one");
            return Cmd.none();
        });
        list.onSubmit(item -> {
            calls.add("submit two");
            return Cmd.none();
        });

        list.handleKey(key(SpecialKeyType.DOWN));
        list.handleKey(key(SpecialKeyType.ENTER));

        assertEquals(List.of("second b", "submit two"), calls);
    }

    @Test
    void mouseIgnoredBeforeFirstRender() {
        ListWidget<String> list = list("a", "b");

        assertSame(DispatchResult.ignored(), list.handleMouse(press(0, 1)));
        assertSame(DispatchResult.ignored(), list.handleMouse(
                mouse(MouseEvent.Action.SCROLL_DOWN, MouseEvent.Button.NONE, 0, 0)));
        assertEquals(OptionalInt.of(0), list.selectedIndex());
        assertEquals("event", assertThrows(NullPointerException.class, () -> list.handleMouse(null)).getMessage());
    }

    @Test
    void clickSelectsRowUnderPointerWithScroll() {
        List<String> changes = new ArrayList<>();
        ListWidget<String> list = numbered(10);
        list.select(5);
        list.render(new ScreenBuffer(20, 10), new Region(2, 1, 10, 3), THEME);
        assertEquals(3, list.scrollOffset());
        list.onSelectionChange(item -> {
            changes.add(item);
            return Cmd.quit();
        });

        DispatchResult result = list.handleMouse(press(4, 2));

        assertSame(Cmd.quit(), consumedCommand(result));
        assertEquals(OptionalInt.of(4), list.selectedIndex());
        assertEquals(List.of("item4"), changes);

        list.handleMouse(press(11, 3));
        assertEquals(OptionalInt.of(5), list.selectedIndex());
    }

    @Test
    void clickOutsideBufferInsideRegionDoesNotThrow() {
        ListWidget<String> list = numbered(10);
        list.render(new ScreenBuffer(5, 3), new Region(0, 0, 5, 10), THEME);

        assertTrue(list.handleMouse(press(4, 8)).isConsumed());
        assertEquals(OptionalInt.of(8), list.selectedIndex());
    }

    @Test
    void clickBelowItemsIsConsumedWithoutChange() {
        AtomicInteger calls = new AtomicInteger();
        ListWidget<String> list = list("a", "b");
        list.onSelectionChange(item -> {
            calls.incrementAndGet();
            return Cmd.quit();
        });
        list.render(new ScreenBuffer(10, 10), new Region(0, 2, 10, 5), THEME);

        assertSame(DispatchResult.consumed(), list.handleMouse(press(3, 4)));
        assertSame(DispatchResult.consumed(), list.handleMouse(press(3, 6)));
        assertEquals(OptionalInt.of(0), list.selectedIndex());
        assertEquals(0, calls.get());
    }

    @Test
    void clickOnSelectedRowCallsNoListener() {
        AtomicInteger calls = new AtomicInteger();
        ListWidget<String> list = list("a", "b");
        list.onSelectionChange(item -> {
            calls.incrementAndGet();
            return Cmd.quit();
        });
        list.render(new ScreenBuffer(10, 10), new Region(0, 0, 10, 5), THEME);

        assertSame(DispatchResult.consumed(), list.handleMouse(press(0, 0)));
        assertEquals(0, calls.get());
    }

    @Test
    void rightClickAndMoveAreIgnored() {
        ListWidget<String> list = list("a", "b");
        list.render(new ScreenBuffer(10, 10), new Region(0, 0, 10, 5), THEME);

        List<MouseEvent> events = List.of(
                mouse(MouseEvent.Action.PRESS, MouseEvent.Button.RIGHT, 0, 1),
                mouse(MouseEvent.Action.PRESS, MouseEvent.Button.MIDDLE, 0, 1),
                mouse(MouseEvent.Action.RELEASE, MouseEvent.Button.LEFT, 0, 1),
                mouse(MouseEvent.Action.RELEASE, MouseEvent.Button.NONE, 0, 1),
                mouse(MouseEvent.Action.DRAG, MouseEvent.Button.LEFT, 0, 1),
                mouse(MouseEvent.Action.MOVE, MouseEvent.Button.NONE, 0, 1),
                mouse(MouseEvent.Action.SCROLL_LEFT, MouseEvent.Button.NONE, 0, 1),
                mouse(MouseEvent.Action.SCROLL_RIGHT, MouseEvent.Button.NONE, 0, 1));
        for (MouseEvent event : events) {
            assertSame(DispatchResult.ignored(), list.handleMouse(event), event.toString());
        }
        assertEquals(OptionalInt.of(0), list.selectedIndex());
    }

    @Test
    void wheelMovesSelection() {
        List<String> changes = new ArrayList<>();
        ListWidget<String> list = list("a", "b", "c");
        list.onSelectionChange(item -> {
            changes.add(item);
            return Cmd.quit();
        });
        list.render(new ScreenBuffer(10, 10), new Region(0, 0, 10, 2), THEME);

        assertSame(Cmd.quit(), consumedCommand(list.handleMouse(
                mouse(MouseEvent.Action.SCROLL_DOWN, MouseEvent.Button.NONE, 1, 1))));
        list.handleMouse(mouse(MouseEvent.Action.SCROLL_DOWN, MouseEvent.Button.NONE, 1, 1));
        assertSame(DispatchResult.consumed(), list.handleMouse(
                mouse(MouseEvent.Action.SCROLL_DOWN, MouseEvent.Button.NONE, 1, 1)));
        list.handleMouse(mouse(MouseEvent.Action.SCROLL_UP, MouseEvent.Button.NONE, 1, 0));
        assertEquals(List.of("b", "c", "b"), changes);
        assertSame(DispatchResult.ignored(), list.handleMouse(
                mouse(MouseEvent.Action.SCROLL_DOWN, MouseEvent.Button.NONE, 1, 2)));

        ListWidget<String> empty = new ListWidget<>(Function.identity());
        empty.render(new ScreenBuffer(10, 10), new Region(0, 0, 10, 2), THEME);
        assertSame(DispatchResult.consumed(), empty.handleMouse(
                mouse(MouseEvent.Action.SCROLL_UP, MouseEvent.Button.NONE, 0, 0)));
        assertSame(DispatchResult.consumed(), empty.handleMouse(press(0, 0)));
    }

    @Test
    void mouseOutsideRegionIsIgnored() {
        ListWidget<String> list = numbered(10);
        list.render(new ScreenBuffer(20, 20), new Region(2, 3, 5, 4), THEME);

        assertSame(DispatchResult.ignored(), list.handleMouse(press(1, 4)));
        assertSame(DispatchResult.ignored(), list.handleMouse(press(7, 4)));
        assertSame(DispatchResult.ignored(), list.handleMouse(press(3, 2)));
        assertSame(DispatchResult.ignored(), list.handleMouse(press(3, 7)));
        assertSame(DispatchResult.ignored(), list.handleMouse(press(Integer.MAX_VALUE, Integer.MAX_VALUE)));
        assertEquals(OptionalInt.of(0), list.selectedIndex());
    }

    @Test
    void mouseIgnoredAfterSetItemsUntilRender() {
        ListWidget<String> list = numbered(5);
        ScreenBuffer screen = new ScreenBuffer(10, 10);
        list.render(screen, new Region(0, 0, 10, 5), THEME);

        list.setItems(List.of("p", "q", "r"));
        assertSame(DispatchResult.ignored(), list.handleMouse(press(0, 2)));
        assertEquals(OptionalInt.of(0), list.selectedIndex());

        list.render(screen, new Region(0, 0, 10, 5), THEME);
        assertTrue(list.handleMouse(press(0, 2)).isConsumed());
        assertEquals(OptionalInt.of(2), list.selectedIndex());
    }

    @Test
    void renderRejectsNullsInOrder() {
        ListWidget<String> list = list("a");
        ScreenBuffer screen = new ScreenBuffer(5, 5);
        Region region = new Region(0, 0, 5, 5);

        assertEquals("screen", assertThrows(NullPointerException.class,
                () -> list.render(null, null, null)).getMessage());
        assertEquals("region", assertThrows(NullPointerException.class,
                () -> list.render(screen, null, null)).getMessage());
        assertEquals("theme", assertThrows(NullPointerException.class,
                () -> list.render(screen, region, null)).getMessage());
    }

    @Test
    void emptyRegionDrawsNothing() {
        ListWidget<String> list = numbered(10);
        list.select(9);
        ScreenBuffer screen = marked(6, 6);
        list.render(screen, new Region(0, 0, 6, 3), THEME);
        assertEquals(7, list.scrollOffset());
        Frame before = marked(6, 6).toFrame();
        ScreenBuffer fresh = marked(6, 6);

        list.render(fresh, new Region(1, 1, 0, 4), THEME);
        list.render(fresh, new Region(1, 1, 4, 0), THEME);

        assertEquals(before, fresh.toFrame());
        assertEquals(7, list.scrollOffset());
        assertSame(DispatchResult.ignored(), list.handleMouse(press(1, 1)));
    }

    @Test
    void fillsRegionWithBaseStyle() {
        ListWidget<String> list = new ListWidget<>(Function.identity());
        ScreenBuffer screen = marked(6, 4);

        list.render(screen, new Region(1, 1, 4, 2), THEME);

        assertEquals("xxxxxx", row(screen, 0));
        assertEquals("x    x", row(screen, 1));
        assertEquals("x    x", row(screen, 2));
        assertEquals("xxxxxx", row(screen, 3));
        assertRowStyle(screen, 1, 1, 5, BASE);
        assertRowStyle(screen, 2, 1, 5, BASE);
        assertEquals(MARK, screen.get(0, 1).style());
        assertEquals(MARK, screen.get(5, 2).style());
    }

    @Test
    void selectedRowStyleDependsOnFocus() {
        ListWidget<String> list = list("ab", "cd");
        list.select(1);
        ScreenBuffer screen = new ScreenBuffer(4, 3);

        list.render(screen, new Region(0, 0, 4, 3), THEME);
        assertEquals("ab  ", row(screen, 0));
        assertEquals("cd  ", row(screen, 1));
        assertRowStyle(screen, 0, 0, 4, BASE);
        assertRowStyle(screen, 1, 0, 4, UNFOCUSED);
        assertRowStyle(screen, 2, 0, 4, BASE);

        list.onFocusGained();
        list.render(screen, new Region(0, 0, 4, 3), THEME);
        assertRowStyle(screen, 0, 0, 4, BASE);
        assertRowStyle(screen, 1, 0, 4, FOCUSED);
    }

    @Test
    void highlightCoversFullRowWidth() {
        ListWidget<String> list = list("ab");
        list.onFocusGained();
        ScreenBuffer screen = marked(10, 2);

        list.render(screen, new Region(2, 1, 6, 1), THEME);

        assertEquals("xxab    xx", row(screen, 1));
        assertRowStyle(screen, 1, 2, 8, FOCUSED);
        assertEquals(MARK, screen.get(1, 1).style());
        assertEquals(MARK, screen.get(8, 1).style());
    }

    @Test
    void stickyScrolling() {
        ListWidget<String> list = numbered(10);
        ScreenBuffer screen = new ScreenBuffer(8, 3);
        Region region = new Region(0, 0, 8, 3);
        list.select(5);

        list.render(screen, region, THEME);
        assertEquals(3, list.scrollOffset());
        assertEquals("item3   ", row(screen, 0));
        assertEquals("item5   ", row(screen, 2));

        list.handleKey(key(SpecialKeyType.UP));
        list.render(screen, region, THEME);
        assertEquals(3, list.scrollOffset());

        list.handleKey(key(SpecialKeyType.UP));
        list.render(screen, region, THEME);
        assertEquals(3, list.scrollOffset());
        assertEquals(OptionalInt.of(3), list.selectedIndex());

        list.handleKey(key(SpecialKeyType.UP));
        list.render(screen, region, THEME);
        assertEquals(2, list.scrollOffset());
        assertEquals("item2   ", row(screen, 0));
        assertEquals("item4   ", row(screen, 2));

        list.handleKey(key(SpecialKeyType.END));
        list.render(screen, region, THEME);
        assertEquals(7, list.scrollOffset());
        assertEquals("item7   ", row(screen, 0));
        assertEquals("item9   ", row(screen, 2));
    }

    @Test
    void shrinkingItemsPullsWindowUp() {
        ListWidget<String> list = numbered(10);
        ScreenBuffer screen = new ScreenBuffer(8, 3);
        Region region = new Region(0, 0, 8, 3);
        list.handleKey(key(SpecialKeyType.END));
        list.render(screen, region, THEME);
        assertEquals(7, list.scrollOffset());

        list.setItems(List.of("p0", "p1", "p2", "p3"));
        assertEquals(OptionalInt.of(3), list.selectedIndex());
        list.render(screen, region, THEME);

        assertEquals(1, list.scrollOffset());
        assertEquals("p1      ", row(screen, 0));
        assertEquals("p2      ", row(screen, 1));
        assertEquals("p3      ", row(screen, 2));
    }

    @Test
    void heightChangeRescrolls() {
        ListWidget<String> list = numbered(10);
        ScreenBuffer screen = new ScreenBuffer(8, 10);
        list.select(5);
        list.render(screen, new Region(0, 0, 8, 3), THEME);
        assertEquals(3, list.scrollOffset());

        list.render(screen, new Region(0, 0, 8, 10), THEME);
        assertEquals(0, list.scrollOffset());

        list.select(9);
        list.render(screen, new Region(0, 0, 8, 10), THEME);
        assertEquals(0, list.scrollOffset());
        list.render(screen, new Region(0, 0, 8, 1), THEME);
        assertEquals(9, list.scrollOffset());
        assertEquals("item9   ", row(screen, 0));
    }

    @Test
    void cutsWideLabelAtRegionEdge() {
        ListWidget<String> list = list("ab" + HAN);
        list.onFocusGained();
        ScreenBuffer screen = marked(6, 1);

        list.render(screen, new Region(1, 0, 3, 1), THEME);

        assertEquals("a", screen.get(1, 0).symbol());
        assertEquals("b", screen.get(2, 0).symbol());
        assertEquals(" ", screen.get(3, 0).symbol());
        assertEquals(FOCUSED, screen.get(3, 0).style());
        assertEquals("x", screen.get(4, 0).symbol());
        assertFalse(screen.get(4, 0).isContinuation());
        assertEquals(MARK, screen.get(4, 0).style());

        ListWidget<String> exact = list("a" + HAN);
        ScreenBuffer fits = new ScreenBuffer(6, 1);
        exact.render(fits, new Region(1, 0, 3, 1), THEME);
        assertEquals("a", fits.get(1, 0).symbol());
        assertEquals(HAN, fits.get(2, 0).symbol());
        assertTrue(fits.get(3, 0).isContinuation());
    }

    @Test
    void sanitizesLabels() {
        ListWidget<String> list = list("a\nb", "c\u0007d");
        ScreenBuffer screen = new ScreenBuffer(5, 2);

        list.render(screen, new Region(0, 0, 5, 2), THEME);

        assertEquals("a b  ", row(screen, 0));
        assertEquals("cd   ", row(screen, 1));
    }

    @Test
    void labelReturningNullThrows() {
        ListWidget<String> list = new ListWidget<>(item -> item.equals("b") ? null : item);
        list.setItems(List.of("a", "b"));
        ScreenBuffer screen = new ScreenBuffer(5, 2);

        NullPointerException e = assertThrows(NullPointerException.class,
                () -> list.render(screen, new Region(0, 0, 5, 2), THEME));

        assertEquals("label returned null", e.getMessage());
        assertEquals("a    ", row(screen, 0));
    }

    @Test
    void labelCalledOnlyForVisibleRows() {
        List<Integer> labeled = new ArrayList<>();
        ListWidget<Integer> list = new ListWidget<>(item -> {
            labeled.add(item);
            return "#" + item;
        });
        List<Integer> items = new ArrayList<>();
        for (int index = 0; index < 1000; index++) {
            items.add(index);
        }
        list.setItems(items);
        list.select(500);

        list.render(new ScreenBuffer(10, 10), new Region(0, 0, 10, 3), THEME);
        assertEquals(List.of(498, 499, 500), labeled);

        labeled.clear();
        list.select(0);
        list.render(new ScreenBuffer(10, 8), new Region(0, 5, 10, 10), THEME);
        assertEquals(List.of(0, 1, 2), labeled);
    }

    // Guards the observable contract only: a cell outside the region never takes a widget style. The
    // whole-region base fill already blanks a wide character cut at either edge before the highlight
    // runs, so this cannot tell a fill highlight from a restyle one; that rule is kept by review.
    @Test
    void wideCharactersCutAtBothRegionEdgesKeepTheirOwnStyle() {
        ListWidget<String> list = list("abc");
        list.onFocusGained();
        ScreenBuffer screen = new ScreenBuffer(8, 1);
        screen.putString(1, 0, HAN, MARK);
        screen.putString(5, 0, HAN, MARK);

        list.render(screen, new Region(2, 0, 4, 1), THEME);

        assertEquals(" ", screen.get(1, 0).symbol());
        assertEquals(MARK, screen.get(1, 0).style());
        assertEquals(" ", screen.get(6, 0).symbol());
        assertFalse(screen.get(6, 0).isContinuation());
        assertEquals(MARK, screen.get(6, 0).style());
        assertEquals(Style.DEFAULT, screen.get(0, 0).style());
        assertEquals(Style.DEFAULT, screen.get(7, 0).style());
        assertRowStyle(screen, 0, 2, 6, FOCUSED);
    }

    @Test
    void renderTwiceGivesEqualFrames() {
        ListWidget<String> list = numbered(10);
        list.select(6);
        ScreenBuffer first = new ScreenBuffer(8, 4);
        ScreenBuffer second = new ScreenBuffer(8, 4);

        list.render(first, new Region(0, 0, 8, 4), THEME);
        int offset = list.scrollOffset();
        list.render(second, new Region(0, 0, 8, 4), THEME);

        assertEquals(first.toFrame(), second.toFrame());
        assertEquals(offset, list.scrollOffset());
    }

    @Test
    void renderLeavesCursorUntouched() {
        ListWidget<String> list = list("a", "b");
        list.onFocusGained();
        ScreenBuffer screen = new ScreenBuffer(8, 4);
        screen.setCursor(new Position(7, 3));

        list.render(screen, new Region(0, 0, 8, 4), THEME);
        assertEquals(Optional.of(new Position(7, 3)), screen.cursor());

        ScreenBuffer hidden = new ScreenBuffer(8, 4);
        list.render(hidden, new Region(0, 0, 8, 4), THEME);
        assertEquals(Optional.empty(), hidden.cursor());
    }

    @Test
    void tabTraversesAwayFromListInFocusRing() {
        ListWidget<String> list = list("a", "b");
        Focusable other = key -> DispatchResult.ignored();
        FocusRing ring = new FocusRing();
        Cmd ignored = Cmd.batch(ring.add(list), ring.add(other));

        assertTrue(list.isFocused());
        assertTrue(ring.dispatch(key(SpecialKeyType.DOWN)).isConsumed());
        assertEquals(OptionalInt.of(1), list.selectedIndex());

        assertTrue(ring.dispatch(key(SpecialKeyType.TAB)).isConsumed());
        assertSame(other, ring.focused().orElseThrow());
        assertFalse(list.isFocused());
    }
}

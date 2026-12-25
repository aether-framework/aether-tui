package de.splatgames.aether.tui.examples.docs.parts;

import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.examples.docs.harness.ProgramRun;
import de.splatgames.aether.tui.examples.docs.harness.Screens;
import de.splatgames.aether.tui.examples.docs.parts.TableView.Task;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.ViewStack;
import de.splatgames.aether.tui.widgets.Table;
import de.splatgames.aether.tui.widgets.Table.Column;
import de.splatgames.aether.tui.widgets.Table.ColumnWidth;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class TableViewTest {

    private static final List<Task> TASKS = List.of(
            new Task("Water the plants", "Ada", 15),
            new Task("Pay rent", "Grace", 5),
            new Task("Paint the kitchen", "Ada", 240));

    @Test
    void theFirstColumnTakesTheRest() throws IOException {
        assertEquals(Screens.expected("parts/table-wide.txt"),
                Screens.draw(36, 5, new TableView(TASKS)::render));
        assertEquals(Screens.expected("parts/table-narrow.txt"),
                Screens.draw(22, 5, new TableView(TASKS)::render));
    }

    @Test
    void sSortsTheRows() throws IOException {
        ViewStack stack = new ViewStack();
        stack.push(new TableView(TASKS));
        try (ProgramRun run = ProgramRun.start(stack, 36, 5)) {
            run.await("Water");
            run.type("s");
            assertEquals(Screens.expected("parts/table-sorted.txt"),
                    run.await(shown -> shown.indexOf("Pay") < shown.indexOf("Water"), "sorted rows"));
        }
    }

    @Test
    void theSelectedRowStaysSelected() {
        Table<String> table = new Table<>(List.of(new Column<>("Task", ColumnWidth.fill(1), row -> row)));
        table.setRows(List.of("b", "a"));
        assertEquals("b", table.selectedRow().orElseThrow());
        table.setRows(List.of("a", "b"));
        assertEquals("a", table.selectedRow().orElseThrow());
        TableView view = new TableView(TASKS);
        assertTrue(view.handle(new Msg.Input(new KeyEvent.CharKey('s', Modifiers.NONE))).isConsumed());
        assertEquals("Water the plants", view.selected().orElseThrow().title());
    }

    @Test
    void columnsWithoutRoomAreLeftOut() {
        Table<String> table = new Table<>(Stream.of("one", "two", "six")
                .map(name -> new Column<String>(name, ColumnWidth.fixed(4), row -> row)).toList());
        table.setRows(List.of("abcdef"));
        assertEquals("one\nabcd\n", Screens.draw(6, 2,
                screen -> table.render(screen, new Region(0, 0, 6, 2), Theme.dark())));
    }

    @Test
    void aNumberThatIsTooLongLosesItsLastDigits() {
        assertTrue(Screens.draw(36, 2, new TableView(List.of(new Task("Paint", "Ada", 12345)))::render)
                .endsWith(" 1234\n"));
    }

    @Test
    void fillColumnsShareTheRest() {
        Table<String> table = new Table<>(List.of(
                new Column<>("two parts", ColumnWidth.fill(2), row -> row),
                new Column<>("one part", ColumnWidth.fill(1), row -> row)));
        table.setRows(List.of("abcdefghijklmno"));
        assertEquals("two parts  one p\nabcdefghij abcde\n", Screens.draw(16, 2,
                screen -> table.render(screen, new Region(0, 0, 16, 2), Theme.dark())));
    }

    @Test
    void aTableNeedsAColumnAndAWidth() {
        assertEquals("columns must not be empty", assertThrows(IllegalArgumentException.class,
                () -> new Table<String>(List.of())).getMessage());
        assertEquals("columns must be positive: 0", assertThrows(IllegalArgumentException.class,
                () -> ColumnWidth.fixed(0)).getMessage());
    }
}

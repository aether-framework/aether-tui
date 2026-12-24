import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

final class TasksTest {

    @Test
    void spaceMarksTheFirstTaskAsDone() {
        Tasks tasks = new Tasks();
        var space = new KeyEvent.CharKey(' ', Modifiers.NONE);
        Cmd _ = tasks.update(new Msg.Input(space));

        String screen = Screens.draw(40, 8, tasks::render);

        assertTrue(screen.contains("> [x] Buy milk"), screen);
    }
}

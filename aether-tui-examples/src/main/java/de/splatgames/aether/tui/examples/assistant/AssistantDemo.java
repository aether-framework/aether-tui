package de.splatgames.aether.tui.examples.assistant;

import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.examples.assistant.session.Session;
import de.splatgames.aether.tui.examples.assistant.tools.Toolbox;
import de.splatgames.aether.tui.examples.assistant.views.MainView;
import de.splatgames.aether.tui.render.Color;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.ViewStack;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Path;
import java.time.InstantSource;

/**
 * An agent-style coding assistant in the terminal, built entirely from Aether TUI.
 *
 * <p>The demo recreates the look and feel of today's AI coding assistants - a welcome banner, a
 * conversation that streams in, tool calls with their results, diffs, permission prompts, a todo
 * list, a spinner with the current activity, slash commands with completion, a mode switch and a
 * footer - without calling any model. Answers are scripted, file reads and searches are real but
 * read-only, and edits and shell commands are simulated: the demo never changes a file and never
 * runs a process.</p>
 *
 * <h2>Try</h2>
 * <ul>
 *   <li>{@code explain pom.xml} - a real read of a file and a description of it;</li>
 *   <li>{@code fix the gradient bug} - todos, a search, a proposed edit with a permission prompt, a
 *       simulated build;</li>
 *   <li>{@code run the tests} - a simulated shell command that asks first;</li>
 *   <li>{@code give me an overview of the project} - real file searches summarized per module;</li>
 *   <li>Shift+Tab to switch to <i>accept edits</i> or <i>plan mode</i> and ask again;</li>
 *   <li>{@code /} for the commands - {@code /model}, {@code /status}, {@code /cost}, {@code /todos},
 *       {@code /clear} - and {@code ?} for the shortcuts;</li>
 *   <li>Esc while the assistant works, and Ctrl+C twice to exit.</li>
 * </ul>
 *
 * <h2>How It Is Built</h2>
 * <ul>
 *   <li>{@code session} - the state of the conversation, confined to the event loop thread;</li>
 *   <li>{@code transcript} - the immutable blocks of the conversation;</li>
 *   <li>{@code agent} - the script and the runner that plays it with ticks and background commands;</li>
 *   <li>{@code tools} - the tools, run on background threads;</li>
 *   <li>{@code ui} - Markdown, wrapping and the transcript layout;</li>
 *   <li>{@code views} - the conversation screen, the permission dialog, the model picker and the
 *       overlays on a {@link ViewStack};</li>
 *   <li>{@code commands} - the slash commands in a command registry.</li>
 * </ul>
 *
 * <h2>Running</h2>
 * <p>Build with {@code mvn -B clean verify}, then run from the repository root in a real terminal:</p>
 * <pre>{@code
 * CP=aether-tui-terminal/target/classes:aether-tui-engine/target/classes
 * CP=$CP:aether-tui-api/target/classes:aether-tui-widgets/target/classes:aether-tui-examples/target/classes
 * java --enable-native-access=ALL-UNNAMED -cp "$CP" de.splatgames.aether.tui.examples.assistant.AssistantDemo
 * }</pre>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class AssistantDemo {

    /**
     * The theme of the demo: the terminal's own background and text color, with the accents of the
     * dark theme.
     *
     * <p>Like the assistants it imitates, the demo never paints a background of its own. With a
     * colored base background the cells that carry text would stand out from the untouched cells
     * around them.</p>
     */
    @NotNull
    private static final Theme THEME = new Theme(Color.DEFAULT, Color.DEFAULT, Theme.dark().accent(),
            Theme.dark().error(), Theme.dark().success());

    /**
     * Prevents instantiation: this class only holds the entry point.
     */
    private AssistantDemo() {
    }

    /**
     * Runs the assistant in the terminal until the user exits.
     *
     * @param args ignored
     * @throws IOException if the terminal cannot be opened or fails while running
     */
    @Blocking
    public static void main(@NotNull final String[] args) throws IOException {
        final InstantSource clock = InstantSource.system();
        final Session session = new Session(Path.of("").toAbsolutePath(), clock.instant());
        final ViewStack stack = new ViewStack();
        stack.push(new MainView(session, Toolbox.standard(), clock));
        try (Terminal terminal = Terminal.open();
             EventLoop loop = EventLoop.builder(terminal).theme(THEME).build()) {
            loop.run(stack);
        }
    }
}

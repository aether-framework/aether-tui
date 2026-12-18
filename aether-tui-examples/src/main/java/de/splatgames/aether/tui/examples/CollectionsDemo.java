package de.splatgames.aether.tui.examples;

import de.splatgames.aether.tui.core.AetherContext;
import de.splatgames.aether.tui.core.Cmd;
import de.splatgames.aether.tui.core.EventLoop;
import de.splatgames.aether.tui.core.MouseMode;
import de.splatgames.aether.tui.core.Msg;
import de.splatgames.aether.tui.input.InputEvent;
import de.splatgames.aether.tui.input.KeyEvent;
import de.splatgames.aether.tui.input.Modifiers;
import de.splatgames.aether.tui.input.MouseEvent;
import de.splatgames.aether.tui.render.Cell;
import de.splatgames.aether.tui.render.ScreenBuffer;
import de.splatgames.aether.tui.render.Style;
import de.splatgames.aether.tui.render.Theme;
import de.splatgames.aether.tui.terminal.Terminal;
import de.splatgames.aether.tui.view.DispatchResult;
import de.splatgames.aether.tui.view.FocusRing;
import de.splatgames.aether.tui.view.Focusable;
import de.splatgames.aether.tui.view.Keymap;
import de.splatgames.aether.tui.view.Region;
import de.splatgames.aether.tui.view.View;
import de.splatgames.aether.tui.view.ViewContext;
import de.splatgames.aether.tui.view.ViewStack;
import de.splatgames.aether.tui.widgets.ListWidget;
import de.splatgames.aether.tui.widgets.TabBar;
import de.splatgames.aether.tui.widgets.Table;
import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A tab bar that switches between a {@link ListWidget} of programming languages and a {@link Table} of
 * made-up processes.
 *
 * <p>The demo shows the collection widgets in a real terminal:</p>
 * <ul>
 *   <li>the <b>tab bar</b> in the first row switches with Left and Right while it has the focus, or
 *       with a click; the tab under the mouse pointer is underlined. Its selection listener swaps the
 *       list and the table in the view's {@link FocusRing}, so Tab always moves between the bar and the
 *       visible content;</li>
 *   <li>the <b>list</b> and the <b>table</b> move their selection with Up, Down, Page Up, Page Down,
 *       Home, End, a click or the mouse wheel, scroll when the selection leaves the visible rows, and
 *       report Enter in the status line. A click on the content also gives it the focus;</li>
 *   <li>the table's columns are a fixed-width PID, a name column that takes the remaining width and a
 *       fixed-width CPU column, so resizing the terminal widens or narrows only the name;</li>
 *   <li>the view's {@link Keymap} binds Ctrl+C and Esc to quit; it is checked before the focus ring.</li>
 * </ul>
 * <p>The view asks for {@link MouseMode#ALL_MOTION}, so the terminal reports pointer motion for the
 * hover highlight as well as clicks and wheel steps.</p>
 *
 * <h2>Running</h2>
 * <p>Build with {@code mvn -B clean verify}, then run from the repository root in a real
 * terminal:</p>
 * <pre>{@code
 * CP=aether-tui-terminal/target/classes:aether-tui-engine/target/classes
 * CP=$CP:aether-tui-api/target/classes:aether-tui-widgets/target/classes:aether-tui-examples/target/classes
 * java --enable-native-access=ALL-UNNAMED -cp "$CP" de.splatgames.aether.tui.examples.CollectionsDemo
 * }</pre>
 *
 * @author Erik Pförtner
 * @see ListWidget
 * @see TabBar
 * @see Table
 * @since 0.1.0
 */
public final class CollectionsDemo {

    /**
     * The items of the language list.
     */
    @NotNull
    @Unmodifiable
    private static final List<String> LANGUAGES = List.of("Ada", "C", "C#", "C++", "Clojure", "COBOL", "Dart",
            "Elixir", "Erlang", "F#", "Fortran", "Go", "Haskell", "Java", "JavaScript", "Kotlin", "Lua", "OCaml",
            "Python", "Rust", "Scala", "Swift", "TypeScript", "Zig");

    /**
     * The command names the made-up processes are built from.
     */
    @NotNull
    @Unmodifiable
    private static final List<String> COMMANDS = List.of("systemd", "sshd", "java -jar build-server.jar",
            "postgres: checkpointer", "nginx: worker process", "containerd", "dockerd", "redis-server *:6379",
            "node dist/server.js", "python3 -m http.server", "cron", "rsyslogd", "dbus-daemon --system",
            "chronyd", "gradle daemon", "bash", "tmux: server", "vim notes.md", "less /var/log/syslog",
            "htop", "git fetch --all", "cargo build --release", "go test ./...", "kubelet", "etcd",
            "prometheus", "grafana-server", "code-server", "mvn -B clean verify", "top");

    /**
     * Prevents instantiation; the demo is only reachable through {@link #main(String[])}.
     */
    private CollectionsDemo() {
    }

    /**
     * Runs the demo until Ctrl+C, Esc or end of input.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * CollectionsDemo.main(new String[0]);
     * }</pre>
     *
     * @param args ignored
     * @throws IOException if standard input or output is not a terminal, or terminal I/O fails
     */
    @Blocking
    public static void main(@NotNull final String[] args) throws IOException {
        final ViewStack stack = new ViewStack();
        stack.push(new CollectionsView());
        try (Terminal terminal = Terminal.open();
             EventLoop loop = EventLoop.builder(terminal).build()) {
            loop.run(stack);
        }
    }

    /**
     * Builds the rows of the process table.
     *
     * <p>The values are derived from the row index, so every run shows the same table.</p>
     *
     * @return one process per command name, in the order of {@link #COMMANDS}; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private static List<Proc> processes() {
        final List<Proc> rows = new ArrayList<>(COMMANDS.size());
        for (int index = 0; index < COMMANDS.size(); index++) {
            rows.add(new Proc(1 + index * 137, COMMANDS.get(index), (index * 37 % 1000) / 10.0));
        }
        return List.copyOf(rows);
    }

    /**
     * One row of the process table.
     *
     * @param pid  the process id
     * @param name the command line; never {@code null}
     * @param cpu  the CPU usage in percent
     */
    private record Proc(int pid, @NotNull String name, double cpu) {
    }

    /**
     * The only view: the tab bar, the visible content, a status line and a help line.
     *
     * <p>Mutated only by the view stack and the listeners of its widgets, all on the event loop
     * thread.</p>
     */
    private static final class CollectionsView implements View {

        /**
         * The bar that switches between the list and the table.
         */
        @NotNull
        private final TabBar tabs = new TabBar();

        /**
         * The content of the first tab.
         */
        @NotNull
        private final ListWidget<String> languages = new ListWidget<>(Function.identity());

        /**
         * The content of the second tab.
         */
        @NotNull
        private final Table<Proc> table = new Table<>(List.of(
                new Table.Column<>("PID", Table.ColumnWidth.fixed(6), proc -> Integer.toString(proc.pid())),
                new Table.Column<>("Name", Table.ColumnWidth.fill(1), Proc::name),
                new Table.Column<>("CPU %", Table.ColumnWidth.fixed(6),
                        proc -> String.format(Locale.ROOT, "%5.1f", proc.cpu()))));

        /**
         * The focus of the bar and the visible content.
         */
        @NotNull
        private final FocusRing focus = new FocusRing();

        /**
         * The quit shortcuts, checked before the focus ring.
         */
        @NotNull
        private final Keymap<Supplier<Cmd>> keymap = new Keymap<>();

        /**
         * The last thing chosen with Enter; empty until then.
         */
        @NotNull
        private String status = "";

        /**
         * Creates the view, fills the widgets and binds the listeners and shortcuts.
         */
        private CollectionsView() {
            this.tabs.setTabs(List.of("Languages", "Processes"));
            this.tabs.onSelectionChange(this::switchTo);
            this.languages.setItems(LANGUAGES);
            this.languages.onSubmit(language -> {
                this.status = "Chosen language: " + language;
                return Cmd.none();
            });
            this.table.setRows(processes());
            this.table.onSubmit(proc -> {
                this.status = "Chosen process " + proc.pid() + ": " + proc.name();
                return Cmd.none();
            });
            this.keymap.bind(new KeyEvent.CharKey('c', Modifiers.CONTROL), "quit", Cmd::quit);
            this.keymap.bind(new KeyEvent.SpecialKey(KeyEvent.SpecialKeyType.ESCAPE, Modifiers.NONE), "quit",
                    Cmd::quit);
        }

        /**
         * Asks for motion events as well as clicks, for the hover highlight of the tab bar.
         *
         * @return {@link MouseMode#ALL_MOTION}; never {@code null}
         */
        @Override
        @Contract(pure = true)
        @NotNull
        public MouseMode mouseMode() {
            return MouseMode.ALL_MOTION;
        }

        /**
         * Puts the bar and the list into the focus ring on the first entry; the bar receives the focus.
         *
         * @param context the handle of this stay; never {@code null}
         * @return the focus commands; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onEnter(@NotNull final ViewContext context) {
            return this.focus.isEmpty() ? Cmd.batch(this.focus.add(this.tabs), this.focus.add(this.languages))
                    : Cmd.none();
        }

        /**
         * Ends the hover highlight, because a covered view receives no motion that would end it.
         *
         * @return the command of the tab bar; never {@code null}
         */
        @Override
        @NotNull
        public Cmd onSuspend() {
            return this.tabs.onHoverExit();
        }

        /**
         * Checks the quit shortcuts first, then routes mouse events to the widgets and keys to the
         * focus ring.
         *
         * @param msg the message; never {@code null}
         * @return the result of the shortcut or the widget; never {@code null}
         */
        @Override
        @NotNull
        public DispatchResult handle(@NotNull final Msg msg) {
            if (msg instanceof Msg.Input(KeyEvent key)) {
                final DispatchResult shortcut = Keymap.dispatch(this.keymap, key);
                if (shortcut.isConsumed()) {
                    return shortcut;
                }
            }
            if (msg instanceof Msg.Input(MouseEvent mouse)) {
                return handleMouse(mouse);
            }
            if (msg instanceof Msg.Input(InputEvent event)) {
                return this.focus.dispatch(event);
            }
            return DispatchResult.ignored();
        }

        /**
         * Hands a mouse event to the tab bar and, unless the pointer is on the bar, to the visible content.
         *
         * <p>The bar always sees the event, so its hover ends when the pointer leaves it. A press the
         * content consumes also moves the focus to the content, which the widgets do not do
         * themselves.</p>
         *
         * @param mouse the mouse event; must not be {@code null}
         * @return the combined result; never {@code null}
         */
        @NotNull
        private DispatchResult handleMouse(@NotNull final MouseEvent mouse) {
            final DispatchResult onBar = this.tabs.handleMouse(mouse);
            if (this.tabs.contains(mouse.x(), mouse.y())) {
                return onBar;
            }
            final Focusable content = content();
            final DispatchResult onContent = content == this.table
                    ? this.table.handleMouse(mouse)
                    : this.languages.handleMouse(mouse);
            if (!onContent.isConsumed()) {
                return onBar;
            }
            final Cmd barCommand = onBar instanceof DispatchResult.Consumed(Cmd command) ? command : Cmd.none();
            final Cmd contentCommand = onContent instanceof DispatchResult.Consumed(Cmd command) ? command
                    : Cmd.none();
            final Cmd focused = mouse.action() == MouseEvent.Action.PRESS && this.focus.contains(content)
                    ? this.focus.focus(content)
                    : Cmd.none();
            return DispatchResult.consumed(Cmd.batch(barCommand, contentCommand, focused));
        }

        /**
         * Swaps the content in the focus ring when the bar selects another tab.
         *
         * <p>Called from inside the bar's key or mouse handler, where the ring may be changed.</p>
         *
         * @param index the index of the newly selected tab
         * @return the commands of the focus changes; never {@code null}
         */
        @NotNull
        private Cmd switchTo(final int index) {
            final Focusable previous = index == 0 ? this.table : this.languages;
            final Focusable next = index == 0 ? this.languages : this.table;
            final Cmd removed = this.focus.remove(previous);
            final Cmd added = this.focus.contains(next) ? Cmd.none() : this.focus.add(next);
            return Cmd.batch(removed, added);
        }

        /**
         * Returns the widget of the selected tab.
         *
         * @return the list for the first tab, the table for the second; never {@code null}
         */
        @Contract(pure = true)
        @NotNull
        private Focusable content() {
            return this.tabs.selectedIndex().orElse(0) == 0 ? this.languages : this.table;
        }

        /**
         * Draws the bar, the visible content, the status and the help line.
         *
         * <p>Rows that do not fit on a small screen are left out.</p>
         *
         * @param screen the buffer to draw into; never {@code null}
         */
        @Override
        public void render(@NotNull final ScreenBuffer screen) {
            final Theme theme = AetherContext.current().theme();
            final Style base = theme.baseStyle();
            final int width = screen.width();
            final int height = screen.height();
            screen.fill(0, 0, width, height, new Cell(" ", base));
            if (height > 0) {
                this.tabs.render(screen, new Region(0, 0, width, 1), theme);
            }
            if (height > 2) {
                final Region body = new Region(0, 2, width, Math.max(0, height - 4));
                if (content() == this.table) {
                    this.table.render(screen, body, theme);
                } else {
                    this.languages.render(screen, body, theme);
                }
            }
            if (height > 1) {
                final String help = "Tab focus  Left/Right tabs  Up/Down/PgUp/PgDn select  Enter choose  Esc quit";
                screen.putString(0, height - 1, this.status.isEmpty() ? help : this.status + "  |  " + help,
                        base.withDim(true));
            }
        }
    }
}

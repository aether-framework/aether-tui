package de.splatgames.aether.tui.examples.assistant.agent;

import de.splatgames.aether.tui.examples.assistant.session.PermissionMode;
import de.splatgames.aether.tui.examples.assistant.session.TodoItem;
import de.splatgames.aether.tui.examples.assistant.tools.ToolRequest;
import de.splatgames.aether.tui.examples.assistant.tools.ToolResult;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a prompt into a scripted answer.
 *
 * <p>There is no language model behind the demo. The agent recognizes a few kinds of prompts by
 * keywords and answers each with a fixed sequence of {@link Step steps}, so every part of the user
 * interface - streaming, thinking, tool calls, diffs, permission dialogs, the todo list - can be
 * seen working:</p>
 * <ul>
 *   <li>any prompt in plan mode - explores the project read-only and proposes a plan;</li>
 *   <li>a prompt naming a file ({@code explain pom.xml}, {@code @README.md}) - reads it and describes
 *       it;</li>
 *   <li>a prompt about a bug or a fix - plans with todos, searches, reads, proposes an edit and runs
 *       the build;</li>
 *   <li>a prompt about tests - runs the test suite;</li>
 *   <li>a prompt about the project, its files or its structure - lists modules and sources;</li>
 *   <li>a greeting, and anything else - a short answer that suggests what to try.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; safe to call from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class ScriptedAgent {

    /** A token that looks like a file path: optionally prefixed with {@code @}, with an extension. */
    @NotNull
    private static final Pattern FILE = Pattern.compile("@?([\\w./-]+\\.(?:java|xml|md|txt|properties|json|yml))");

    /** The source file the bug-fix scenario reads and "edits". */
    @NotNull
    private static final String DEMO_SOURCE =
            "aether-tui-examples/src/main/java/de/splatgames/aether/tui/examples/RenderDemo.java";

    /** The most lines of a read file an answer quotes. */
    private static final int QUOTED_LINES = 8;

    /**
     * Creates the agent.
     */
    public ScriptedAgent() {
    }

    /**
     * Returns the steps that answer a prompt.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * List<Step> steps = new ScriptedAgent().plan("explain pom.xml", PermissionMode.DEFAULT);
     * // [Think[], Use[request=ToolRequest[tool=Read, target=pom.xml, ...]], Summarize[...]]
     * }</pre>
     *
     * @param prompt the submitted prompt; must not be {@code null}
     * @param mode   the permission mode; plan mode always answers with a plan; must not be {@code null}
     * @return the steps in order; never empty; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    public List<Step> plan(@NotNull final String prompt, @NotNull final PermissionMode mode) {
        Objects.requireNonNull(prompt, "prompt");
        Objects.requireNonNull(mode, "mode");
        final String text = prompt.toLowerCase(Locale.ROOT);
        if (mode == PermissionMode.PLAN) {
            return planning();
        }
        final Optional<String> file = mentionedFile(prompt);
        if (file.isPresent()) {
            return readFile(file.get());
        }
        if (containsAny(text, "bug", "fix", "broken", "error")) {
            return fixBug();
        }
        if (containsAny(text, "test")) {
            return runTests();
        }
        if (containsAny(text, "structure", "project", "files", "modules", "overview", "codebase")) {
            return exploreProject();
        }
        if (containsAny(text, "hello", "hi ", "hey") || text.equals("hi")) {
            return List.of(new Step.Say("Hi! What would you like to work on today?"));
        }
        return fallback();
    }

    /**
     * Returns the first file path a prompt mentions.
     *
     * @param prompt the prompt; must not be {@code null}
     * @return the path without a leading {@code @}, or empty; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    static Optional<String> mentionedFile(@NotNull final String prompt) {
        final Matcher matcher = FILE.matcher(prompt);
        return matcher.find() ? Optional.of(matcher.group(1)) : Optional.empty();
    }

    /**
     * Returns whether a text contains one of the words.
     *
     * @param text  the lower-case text; must not be {@code null}
     * @param words the words; must not be {@code null}
     * @return {@code true} if any word occurs in the text
     */
    @Contract(pure = true)
    private static boolean containsAny(@NotNull final String text, @NotNull final String... words) {
        for (final String word : words) {
            if (text.contains(word)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns a tool call step.
     *
     * @param tool    the tool name; must not be {@code null}
     * @param target  the path, pattern or command; must not be {@code null}
     * @param payload the lines a simulated tool returns; must not be {@code null}
     * @return the step; never {@code null}
     */
    @Contract(value = "_, _, _ -> new", pure = true)
    @NotNull
    private static Step use(@NotNull final String tool, @NotNull final String target,
                            @NotNull final List<String> payload) {
        return new Step.Use(new ToolRequest(tool, target, payload));
    }

    /**
     * Returns a todo list step with the given statuses.
     *
     * @param statuses one status per todo of the bug-fix plan, in order; must not be {@code null}
     * @return the step; never {@code null}
     */
    @Contract(value = "_ -> new", pure = true)
    @NotNull
    private static Step todos(@NotNull final TodoItem.Status... statuses) {
        final List<String> texts = List.of("Find where the status line is rendered",
                "Fix the off-by-one in the gradient width", "Build and verify the examples module");
        return new Step.Todos(List.of(
                new TodoItem(texts.get(0), statuses[0]),
                new TodoItem(texts.get(1), statuses[1]),
                new TodoItem(texts.get(2), statuses[2])));
    }

    /**
     * Returns the plan-mode answer: explore read-only, then propose a plan.
     *
     * @return the steps; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private static List<Step> planning() {
        return List.of(
                new Step.Think(),
                use("Glob", "**/pom.xml", List.of()),
                use("Grep", "class \\w+Demo", List.of()),
                new Step.Think(),
                new Step.Say("""
                        Here is what I would do - nothing has been changed yet:

                        ## Plan

                        1. **Find the entry point.** Locate the demo's `main` method and how it builds the \
                        `EventLoop` and the `ViewStack`.
                        2. **Isolate the change.** Keep the edit inside one view so the rest of the stack is \
                        untouched.
                        3. **Add a regression test** for the behavior before changing it.
                        4. **Verify** with `mvn -B clean verify`.

                        Switch plan mode off with **shift+tab** and ask me again when you want me to go ahead."""));
    }

    /**
     * Returns the answer that reads a file and describes it.
     *
     * @param path the relative path; must not be {@code null}
     * @return the steps; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private static List<Step> readFile(@NotNull final String path) {
        return List.of(
                new Step.Think(),
                use("Read", path, List.of()),
                new Step.Summarize(result -> describe(path, result)));
    }

    /**
     * Builds the description of a read file.
     *
     * @param path   the path that was read; must not be {@code null}
     * @param result the result of the read; must not be {@code null}
     * @return the answer in Markdown; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static String describe(@NotNull final String path, @NotNull final ToolResult result) {
        if (!result.success()) {
            return "I couldn't read `" + path + "`: " + result.summary()
                    + ". Paths are relative to the directory the demo was started in.";
        }
        final List<String> lines = result.lines();
        final long blank = lines.stream().filter(String::isBlank).count();
        final String language = path.endsWith(".java") ? "java" : path.endsWith(".xml") ? "xml" : "";
        final StringBuilder answer = new StringBuilder()
                .append("`").append(path).append("` has **").append(lines.size()).append(" lines** (")
                .append(blank).append(" of them blank). It starts like this:\n\n")
                .append("```").append(language).append('\n');
        lines.stream().limit(QUOTED_LINES).forEach(line -> answer.append(line).append('\n'));
        answer.append("```\n\n");
        if (path.endsWith("pom.xml")) {
            answer.append("It is a **Maven POM**: it declares the coordinates, the modules or dependencies, "
                    + "and the plugin configuration of the build.");
        } else if (path.endsWith(".java")) {
            answer.append("It is a **Java source file**. Ask me to *fix a bug* in it to see an edit with a "
                    + "permission prompt.");
        } else {
            answer.append("Ask me about a specific part of it if you want more detail.");
        }
        return answer.toString();
    }

    /**
     * Returns the bug-fix answer with todos, searching, an edit and a build.
     *
     * @return the steps; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private static List<Step> fixBug() {
        final TodoItem.Status pending = TodoItem.Status.PENDING;
        final TodoItem.Status active = TodoItem.Status.IN_PROGRESS;
        final TodoItem.Status done = TodoItem.Status.COMPLETED;
        return List.of(
                new Step.Think(),
                new Step.Say("I'll track this with a short todo list and start by finding the code involved."),
                todos(active, pending, pending),
                use("Grep", "Color\\.lerp", List.of()),
                use("Read", DEMO_SOURCE, List.of()),
                new Step.Think(),
                todos(done, active, pending),
                new Step.Say("The gradient divides by the full width, so its last cell never reaches the end "
                        + "color. Here is the fix:"),
                use("Update", DEMO_SOURCE, List.of(
                        " for (int i = 0; i < width; i++) {",
                        "-    double t = (double) i / width;",
                        "+    double t = width == 1 ? 0.0 : (double) i / (width - 1);",
                        "     Color color = Color.lerp(from, to, t);")),
                todos(done, done, active),
                use("Bash", "mvn -B -q -pl aether-tui-examples -am verify", List.of(
                        "[INFO] Scanning for projects...",
                        "[INFO] Tests run: 1525, Failures: 0, Errors: 0, Skipped: 69",
                        "[INFO] BUILD SUCCESS")),
                todos(done, done, done),
                new Step.Say("""
                        Done. The gradient now spans the whole width:

                        - **Cause:** `t` was computed as `i / width`, which stops one step short of `1.0`.
                        - **Fix:** divide by `width - 1`, with a guard for a one-cell gradient.
                        - **Verified:** the examples module builds and all tests pass.

                        ```java
                        double t = width == 1 ? 0.0 : (double) i / (width - 1);
                        ```"""));
    }

    /**
     * Returns the answer that runs the test suite.
     *
     * @return the steps; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private static List<Step> runTests() {
        return List.of(
                new Step.Think(),
                use("Bash", "mvn -B test", List.of(
                        "[INFO] Aether TUI Terminal ........................ SUCCESS",
                        "[INFO] Aether TUI Engine .......................... SUCCESS",
                        "[INFO] Aether TUI API ............................. SUCCESS",
                        "[INFO] Aether TUI Widgets ......................... SUCCESS",
                        "[INFO] Tests run: 1525, Failures: 0, Errors: 0, Skipped: 69",
                        "[INFO] BUILD SUCCESS")),
                new Step.Say("All **1525 tests** pass. The 69 skipped tests are the macOS- and Windows-only "
                        + "suites, which only run on those systems."));
    }

    /**
     * Returns the answer that explores the project layout.
     *
     * @return the steps; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private static List<Step> exploreProject() {
        return List.of(
                new Step.Think(),
                use("Glob", "**/pom.xml", List.of()),
                new Step.Summarize(result -> "Found **" + result.lines().size() + " Maven POMs**. "
                        + "Let me look at the sources, too."),
                use("Glob", "**/src/main/java/**/*.java", List.of()),
                new Step.Summarize(ScriptedAgent::moduleOverview));
    }

    /**
     * Builds the module overview from a list of source paths.
     *
     * @param result the result of the source glob; must not be {@code null}
     * @return the answer in Markdown; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    private static String moduleOverview(@NotNull final ToolResult result) {
        final StringBuilder answer = new StringBuilder("This is a multi-module Maven build with **")
                .append(result.lines().size()).append(" production sources**:\n\n");
        result.lines().stream()
                .map(path -> path.contains("/") ? path.substring(0, path.indexOf('/')) : "(root)")
                .distinct()
                .forEach(module -> answer.append("- `").append(module).append("` - ")
                        .append(result.lines().stream().filter(p -> p.startsWith(module + "/")).count())
                        .append(" files\n"));
        return answer.append("\nThe layers build on each other: terminal, engine, api, widgets, and the examples "
                + "on top.").toString();
    }

    /**
     * Returns the answer for prompts the script does not recognize.
     *
     * @return the steps; never {@code null}
     */
    @Contract(pure = true)
    @NotNull
    @Unmodifiable
    private static List<Step> fallback() {
        return List.of(
                new Step.Think(),
                new Step.Say("""
                        I'm a **scripted assistant** - this demo shows what an agent-style terminal \
                        application built with Aether TUI can look like, without calling any model.

                        Try one of these:

                        - `explain pom.xml` - reads a real file and describes it
                        - `fix the gradient bug` - todos, search, an edit with a permission prompt, a build
                        - `run the tests` - a simulated shell command
                        - `give me an overview of the project` - lists the modules

                        Press **shift+tab** to switch to *accept edits* or *plan mode*, type `/` for commands, \
                        and `?` for shortcuts."""));
    }
}

/**
 * Small runnable demos that exercise the public API of Aether TUI in a real terminal or on
 * standard output.
 *
 * <p>Every class in this package is a {@code final} class with a private constructor and a
 * {@code main} method; none of them is meant to be called from other code. The demos are not
 * published as a Maven artifact.</p>
 * <ul>
 *   <li>{@link de.splatgames.aether.tui.examples.RawInputDemo} - prints the raw bytes of every
 *       key press and reports terminal resizes;</li>
 *   <li>{@link de.splatgames.aether.tui.examples.InputEventDemo} - decodes key presses, mouse
 *       actions, pastes and resizes into input events and prints them;</li>
 *   <li>{@link de.splatgames.aether.tui.examples.RenderDemo} - renders two frames of a styled
 *       screen with the render layer alone;</li>
 *   <li>{@link de.splatgames.aether.tui.examples.ViewStackDemo} - a form with focus traversal, a
 *       modal dialog with hoverable buttons and self-closing toasts on a view stack;</li>
 *   <li>{@link de.splatgames.aether.tui.examples.CommandDemo} - one command registry run from
 *       process arguments or as slash commands in a prompt, with Tab completion and a help
 *       overlay;</li>
 *   <li>{@link de.splatgames.aether.tui.examples.TeaViewDemo} - a counter written in the Elm
 *       Architecture with a loading task, an animation and a confirm dialog;</li>
 *   <li>{@link de.splatgames.aether.tui.examples.TextInputDemo} - a chat-like form of two text
 *       inputs with placeholders, focus traversal, paste, scrolling and change and submit
 *       listeners;</li>
 *   <li>{@link de.splatgames.aether.tui.examples.CollectionsDemo} - a tab bar switching between a
 *       list and a table, with keyboard and mouse selection, hover and scrolling;</li>
 *   <li>{@link de.splatgames.aether.tui.examples.SpinnerDemo} - the built-in spinner frame sets,
 *       starting and stopping, color transitions, a spinner for a background job and suspension
 *       while a view covers them;</li>
 *   <li>{@link de.splatgames.aether.tui.examples.assistant.AssistantDemo} - an agent-style coding assistant
 *       with streaming answers, tool calls, diffs, permission prompts, a todo list, slash commands and
 *       permission modes, organized in its own sub-packages.</li>
 * </ul>
 *
 * <h2>Running</h2>
 * <p>Build with {@code mvn -B clean verify}, then start a demo from the repository root with the
 * class directories of the modules it uses on the class path. The two input demos need a real
 * terminal and native access:</p>
 * <pre>{@code
 * java --enable-native-access=ALL-UNNAMED \
 *      -cp aether-tui-terminal/target/classes:aether-tui-examples/target/classes \
 *      de.splatgames.aether.tui.examples.RawInputDemo
 * }</pre>
 * <p>The command demo runs a single command without a terminal when it is given arguments:</p>
 * <pre>{@code
 * CP=aether-tui-terminal/target/classes:aether-tui-engine/target/classes
 * CP=$CP:aether-tui-api/target/classes:aether-tui-examples/target/classes
 * java -cp "$CP" de.splatgames.aether.tui.examples.CommandDemo echo --times 2 hello
 * }</pre>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
package de.splatgames.aether.tui.examples;

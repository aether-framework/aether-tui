package de.splatgames.aether.tui.examples.docs.tutorial;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import de.splatgames.aether.tui.examples.docs.harness.Screens;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The complete files that the tutorial shows are the compiled sources without package line and region markers. */
final class WholeFilesTest {

    private static final String SOURCES =
            "src/test/java/de/splatgames/aether/tui/examples/docs/tutorial/";

    @ParameterizedTest
    @ValueSource(strings = {
        "part1/TaskView.java", "part2/TaskView.java", "part3/TaskView.java", "part3/ConfirmDialog.java",
        "part4/TaskView.java", "part5/Task.java", "part5/TaskFile.java", "part5/TaskList.java",
        "part5/TaskView.java", "part5/ConfirmDialog.java", "part5/TaskCommands.java", "part5/Tasks.java"})
    void isTheCompiledSource(String name) throws IOException {
        Path module = Files.isDirectory(Path.of(SOURCES)) ? Path.of("") : Path.of("aether-tui-examples");
        String source = Files.readAllLines(module.resolve(SOURCES + name)).stream()
                .filter(line -> !line.startsWith("package "))
                .filter(line -> !line.strip().startsWith("// @"))
                .collect(Collectors.joining("\n"))
                .strip()
                .replaceAll("\n{3,}", "\n\n");
        assertEquals(source + "\n", Screens.expected("tutorial/" + name.replace(".java", ".txt")));
    }
}

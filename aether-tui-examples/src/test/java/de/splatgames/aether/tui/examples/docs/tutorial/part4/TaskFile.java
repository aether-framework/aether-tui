package de.splatgames.aether.tui.examples.docs.tutorial.part4;

// @start region="tutorial-4-file"
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;

public final class TaskFile {

    private final Path path;

    public TaskFile(Path path) {
        this.path = path;
    }

    /** Reads the tasks. A file that does not exist holds none. */
    public List<Task> read() throws IOException {
        if (Files.notExists(path)) {
            return List.of();
        }
        return Files.readAllLines(path).stream()
                .filter(line -> !line.isBlank())
                .map(Task::parse)
                .toList();
    }

    /** Writes a second file and then renames it: no half file is left. */
    public void write(List<Task> tasks) throws IOException {
        Path next = path.resolveSibling(path.getFileName() + ".new");
        Files.write(next, tasks.stream().map(Task::line).toList());
        Files.move(next, path, StandardCopyOption.REPLACE_EXISTING);
    }
}
// @end

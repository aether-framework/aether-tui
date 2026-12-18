package de.splatgames.aether.tui.examples.assistant.tools;

import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Reads a file from the working directory.
 *
 * <p>The target is a path relative to the working directory. A path that leaves the working
 * directory, does not exist or is not a regular file fails with a message instead of an exception.
 * The output is the file's lines; the transcript shows only the first few.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; safe to call from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class ReadTool implements Tool {

    /** The largest file read, in bytes; larger files are refused rather than loaded. */
    private static final long MAX_BYTES = 512 * 1024;

    /**
     * Creates the tool.
     */
    public ReadTool() {
    }

    /**
     * Returns {@code Read}.
     *
     * @return the tool name; never {@code null}
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public String name() {
        return "Read";
    }

    /**
     * Returns {@code true}: reading changes nothing.
     *
     * @return {@code true}
     */
    @Override
    @Contract(pure = true)
    public boolean readOnly() {
        return true;
    }

    /**
     * Reads the target file.
     *
     * @param request          the call; its target is the relative path; must not be {@code null}
     * @param workingDirectory the directory the path resolves against; must not be {@code null}
     * @return the lines, or a failure if the path is outside the working directory, missing, not a
     *         regular file or too large; never {@code null}
     * @throws IOException if reading the file fails
     */
    @Override
    @Blocking
    @NotNull
    public ToolResult execute(@NotNull final ToolRequest request, @NotNull final Path workingDirectory)
            throws IOException {
        Objects.requireNonNull(request, "request");
        final Path base = workingDirectory.toAbsolutePath().normalize();
        final Path file = base.resolve(request.target()).normalize();
        if (!file.startsWith(base)) {
            return ToolResult.failure("Path is outside the working directory: " + request.target());
        }
        if (!Files.isRegularFile(file)) {
            return ToolResult.failure("File does not exist: " + request.target());
        }
        if (Files.size(file) > MAX_BYTES) {
            return ToolResult.failure("File is too large to read: " + request.target());
        }
        final List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        return new ToolResult(true, "Read " + lines.size() + (lines.size() == 1 ? " line" : " lines"), lines);
    }
}

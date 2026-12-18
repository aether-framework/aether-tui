package de.splatgames.aether.tui.examples.assistant.tools;

import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.MalformedInputException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Stream;

/**
 * Searches the Java sources of the working directory for a regular expression.
 *
 * <p>The target is the expression. Every {@code .java} file outside the directories
 * {@link GlobTool} skips is searched line by line; the output lists matches as
 * {@code path:line: text}, at most {@value #MAX_MATCHES} of them. An invalid expression fails with its
 * syntax error.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; safe to call from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class GrepTool implements Tool {

    /** The most matches a call returns. */
    private static final int MAX_MATCHES = 50;

    /**
     * Creates the tool.
     */
    public GrepTool() {
    }

    /**
     * Returns {@code Grep}.
     *
     * @return the tool name; never {@code null}
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public String name() {
        return "Grep";
    }

    /**
     * Returns {@code true}: searching changes nothing.
     *
     * @return {@code true}
     */
    @Override
    @Contract(pure = true)
    public boolean readOnly() {
        return true;
    }

    /**
     * Searches the Java sources for the target expression.
     *
     * @param request          the call; its target is the regular expression; must not be {@code null}
     * @param workingDirectory the directory searched; must not be {@code null}
     * @return the matches, or a failure for an invalid expression; never {@code null}
     * @throws IOException if walking the directory or reading a file fails
     */
    @Override
    @Blocking
    @NotNull
    public ToolResult execute(@NotNull final ToolRequest request, @NotNull final Path workingDirectory)
            throws IOException {
        Objects.requireNonNull(request, "request");
        final Pattern pattern;
        try {
            pattern = Pattern.compile(request.target());
        } catch (final PatternSyntaxException e) {
            return ToolResult.failure("Invalid pattern: " + e.getDescription());
        }
        final Path base = workingDirectory.toAbsolutePath().normalize();
        final List<Path> files;
        try (Stream<Path> walk = Files.walk(base)) {
            files = walk.filter(Files::isRegularFile)
                    .filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> !GlobTool.skipped(base.relativize(path)))
                    .sorted()
                    .toList();
        } catch (final UncheckedIOException e) {
            throw e.getCause();
        }
        final List<String> matches = new ArrayList<>();
        for (final Path file : files) {
            final List<String> lines;
            try {
                lines = Files.readAllLines(file, StandardCharsets.UTF_8);
            } catch (final MalformedInputException e) {
                continue;
            }
            for (int i = 0; i < lines.size() && matches.size() < MAX_MATCHES; i++) {
                if (pattern.matcher(lines.get(i)).find()) {
                    matches.add(base.relativize(file) + ":" + (i + 1) + ": " + lines.get(i).strip());
                }
            }
            if (matches.size() >= MAX_MATCHES) {
                break;
            }
        }
        return new ToolResult(true, "Found " + matches.size() + (matches.size() == 1 ? " match" : " matches")
                + " in " + files.size() + " files", matches);
    }
}

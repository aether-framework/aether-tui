package de.splatgames.aether.tui.examples.assistant.tools;

import org.jetbrains.annotations.Blocking;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Finds files in the working directory by a glob pattern.
 *
 * <p>The target is a glob such as {@code **}{@code /*.java}, matched against paths relative to the
 * working directory. Build output ({@code target}), version control metadata ({@code .git}) and IDE
 * directories are skipped. The output lists the matching paths in sorted order, at most
 * {@value #MAX_RESULTS} of them.</p>
 *
 * <h2>Thread Safety</h2>
 * <p>Stateless; safe to call from any thread.</p>
 *
 * @author Erik Pförtner
 * @since 0.1.0
 */
public final class GlobTool implements Tool {

    /** The most paths a call returns. */
    private static final int MAX_RESULTS = 200;

    /**
     * Creates the tool.
     */
    public GlobTool() {
    }

    /**
     * Returns whether a relative path lies in a directory the search skips.
     *
     * @param relative the path relative to the working directory; must not be {@code null}
     * @return {@code true} for paths under build output, version control or IDE directories
     */
    @Contract(pure = true)
    static boolean skipped(@NotNull final Path relative) {
        for (final Path part : relative) {
            final String name = part.toString();
            if (name.equals("target") || name.equals(".git") || name.equals(".idea") || name.equals(".claude")
                    || name.equals("node_modules")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Returns {@code Glob}.
     *
     * @return the tool name; never {@code null}
     */
    @Override
    @Contract(pure = true)
    @NotNull
    public String name() {
        return "Glob";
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
     * Lists the files matching the target pattern.
     *
     * @param request          the call; its target is the glob; must not be {@code null}
     * @param workingDirectory the directory searched; must not be {@code null}
     * @return the matching relative paths, sorted; never {@code null}
     * @throws IOException if walking the directory fails
     */
    @Override
    @Blocking
    @NotNull
    public ToolResult execute(@NotNull final ToolRequest request, @NotNull final Path workingDirectory)
            throws IOException {
        Objects.requireNonNull(request, "request");
        final Path base = workingDirectory.toAbsolutePath().normalize();
        final PathMatcher matcher = FileSystems.getDefault().getPathMatcher("glob:" + request.target());
        final List<String> matches;
        try (Stream<Path> walk = Files.walk(base)) {
            matches = walk.filter(Files::isRegularFile)
                    .map(base::relativize)
                    .filter(relative -> !skipped(relative))
                    .filter(matcher::matches)
                    .map(Path::toString)
                    .sorted()
                    .limit(MAX_RESULTS)
                    .toList();
        }
        return new ToolResult(true, "Found " + matches.size() + (matches.size() == 1 ? " file" : " files"),
                matches);
    }
}

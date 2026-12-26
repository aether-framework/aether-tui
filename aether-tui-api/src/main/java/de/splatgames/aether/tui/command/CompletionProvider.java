package de.splatgames.aether.tui.command;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Unmodifiable;

import java.util.List;

/**
 * Answers a line and a cursor position with suggestions for the word under the cursor.
 *
 * <p>Completion is live: it is asked while the user types, not generated as a shell script. The
 * {@link CommandRegistry} is a provider for whole command lines - it completes command names,
 * subcommands and option names itself - and hands the values of options and arguments to the
 * provider attached to that option or argument with {@code withCompleter}.</p>
 *
 * <h2>Contract</h2>
 * <ul>
 *   <li>Candidates are for {@link CompletionRequest#word()} and are returned in display order.</li>
 *   <li>Filtering - by prefix, fuzzy or not at all - is the provider's decision; the registry
 *       passes the result of an argument's provider on unfiltered, with one exception: before
 *       {@code --} it leaves out candidates for an argument whose value starts with a dash and has
 *       two or more characters, because the parser would read them as an option. After
 *       {@code --} they are passed on.</li>
 *   <li>The provider must not return {@code null} or a list containing {@code null}; the registry
 *       reports either as a {@link NullPointerException}. Exceptions propagate.</li>
 * </ul>
 *
 * <h2>Thread Safety</h2>
 * <p>A provider is called on the thread asking for completion - in a session the event loop
 * thread, on every Tab press - so it must be fast and must not block. A provider whose data comes
 * from slow storage keeps a cache that a background {@code Cmd.run} refreshes.</p>
 *
 * <h2>Putting It Together — A Realistic Example</h2>
 * <pre>{@code
 * CompletionProvider branches = request -> repository.cachedBranchNames().stream()
 *         .filter(branch -> branch.startsWith(request.word()))
 *         .sorted()
 *         .map(branch -> Candidate.of(branch, "branch"))
 *         .toList();
 *
 * static final PositionalSpec.Single<String> BRANCH = PositionalSpec.single("branch").withCompleter(branches);
 *
 * // in a prompt view, on Tab:
 * List<Candidate> candidates = registry.complete(new CompletionRequest(line, cursor));
 * if (candidates.size() == 1) {
 *     CompletionRequest applied = new CompletionRequest(line, cursor).apply(candidates.getFirst());
 *     line = applied.line();
 *     cursor = applied.cursor();
 * }
 * }</pre>
 *
 * @author Erik Pförtner
 * @see CompletionRequest
 * @see Candidate
 * @see CommandRegistry#complete(CompletionRequest)
 * @since 0.1.0
 */
@FunctionalInterface
public interface CompletionProvider {

    /**
     * Returns the candidates for the word under the cursor.
     *
     * <h4>Example</h4>
     * <pre>{@code
     * CompletionProvider scopes = request -> Stream.of("user", "project")
     *         .filter(scope -> scope.startsWith(request.word()))
     *         .map(Candidate::of)
     *         .toList();
     * }</pre>
     *
     * @param request the line, the cursor and the word analysis; never {@code null}
     * @return the candidates in display order, possibly empty; must not be {@code null} nor contain
     *         {@code null}
     */
    @NotNull
    @Unmodifiable
    List<Candidate> complete(@NotNull final CompletionRequest request);
}

package de.splatgames.aether.tui.examples.docs.commands;

import de.splatgames.aether.tui.command.Candidate;
import de.splatgames.aether.tui.command.CommandRegistry;
import de.splatgames.aether.tui.command.CompletionRequest;
import de.splatgames.aether.tui.widgets.TextInput;

import java.util.List;
import java.util.stream.Collectors;

/** Completes the command in a text field. */
final class CommandCompletion {

    // @start region="complete-commands-field"
    private final CommandRegistry registry;
    private final TextInput input;
    private List<Candidate> candidates = List.of();

    CommandCompletion(CommandRegistry registry, TextInput input) {
        this.registry = registry;
        this.input = input;
    }

    void complete() {
        String text = input.text();
        if (!text.startsWith("/") || input.cursor() == 0) {
            return;
        }
        var request = new CompletionRequest(text.substring(1), input.cursor() - 1);
        candidates = registry.complete(request);
        if (candidates.size() == 1) {
            var completed = request.apply(candidates.getFirst());
            input.setText("/" + completed.line());
            input.setCursor(completed.cursor() + 1);
            clear();
        }
    }

    void clear() {
        candidates = List.of();
    }
    // @end

    // @start region="complete-commands-hint"
    String hint() {
        return candidates.stream()
                .map(Candidate::display)
                .collect(Collectors.joining("  "));
    }
    // @end
}

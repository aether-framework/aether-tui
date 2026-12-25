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

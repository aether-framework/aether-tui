private final PositionalSpec.Single<Integer> number =
        PositionalSpec.<Integer>single("number", Integer::parseInt)
                .withDescription("the number that list shows")
                .withCompleter(this::openNumbers);

private List<Candidate> openNumbers(CompletionRequest request) {
    var all = tasks.all();
    return IntStream.rangeClosed(1, all.size())
            .filter(n -> !all.get(n - 1).done())
            .filter(n -> String.valueOf(n).startsWith(request.word()))
            .mapToObj(n -> new Candidate(String.valueOf(n),
                    n + " " + all.get(n - 1).title(), "", true))
            .toList();
}

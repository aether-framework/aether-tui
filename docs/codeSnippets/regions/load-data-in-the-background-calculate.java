private static final ExecutorService CALCULATIONS =
        Executors.newSingleThreadExecutor(
                Thread.ofPlatform().daemon().factory());

private Cmd calculate() {
    List<String> copy = List.copyOf(titles);
    return Cmd.run(
            () -> CALCULATIONS.submit(() -> longest(copy)).get(),
            Calculated::new, Failed::new);
}

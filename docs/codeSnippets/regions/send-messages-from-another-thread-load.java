private Cmd load() {
    int request = ++lastRequest;
    return Cmd.run(() -> Files.readAllLines(file),
            loaded -> new Loaded(request, loaded),
            cause -> new LoadFailed(request, cause));
}

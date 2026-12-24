private final EventLoop loop;
private final ImportProgress progress = new ImportProgress();

ImportTasks(EventLoop loop, List<Path> files) {
    this.loop = loop;
    this.files = List.copyOf(files);
}

private Cmd startImport() {
    return Cmd.run(this::readAll, Imported::new, ImportFailed::new);
}

private List<String> readAll() throws IOException {
    List<String> titles = new ArrayList<>();
    for (int done = 0; done < files.size(); done++) {
        titles.addAll(Files.readAllLines(files.get(done)));
        progress.report(loop, done + 1, files.size());
    }
    return titles;
}

private void showProgress() {
    ImportProgress.Progress latest = progress.take();
    status = latest.done() + " of " + latest.total() + " files";
}

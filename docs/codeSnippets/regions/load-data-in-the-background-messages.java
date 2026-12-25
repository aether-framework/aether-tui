record Loaded(List<String> titles) implements Msg { }

record LoadFailed(Exception cause) implements Msg { }

private final Callable<List<String>> source;
private List<String> titles = List.of();
private String status = "Loading, please wait";

LoadTasks(Callable<List<String>> source) {
    this.source = source;
}

record Loaded(List<String> titles) implements Msg { }

record LoadFailed(Exception cause) implements Msg { }

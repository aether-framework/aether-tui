public static void main(String[] args) throws IOException {
    try (Terminal terminal = Terminal.open();
            EventLoop loop = EventLoop.builder(terminal)
                    .escapeTimeout(escapeTimeout(System.getenv()))
                    .build()) {
        loop.run(new Tasks());
    }
}

/** The server sets SSH_CONNECTION in every session over SSH. */
static Duration escapeTimeout(Map<String, String> environment) {
    boolean remote = environment.containsKey("SSH_CONNECTION");
    return Duration.ofMillis(remote ? 200 : 50);
}

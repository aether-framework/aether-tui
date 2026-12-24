private static final Path FILE = Path.of("tasks.txt");

public static void main(String[] args) throws IOException {
    int status = args.length > 0
            ? TasksCli.run(FILE, List.of(args), System.out, System.err)
            : openScreen();
    System.exit(status);
}

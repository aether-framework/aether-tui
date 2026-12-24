/** Turns "tag add --help" into "help tag add". */
static List<String> helpFirst(List<String> args) {
    int help = args.indexOf("--help");
    int end = args.indexOf("--");
    if (help < 0 || (end >= 0 && end < help)) {
        return args;
    }
    List<String> words = new ArrayList<>(List.of("help"));
    args.stream().takeWhile(word -> !word.startsWith("-")).forEach(words::add);
    return words;
}

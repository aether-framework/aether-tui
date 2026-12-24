final class Wrap {

    private Wrap() {
    }

    static List<String> lines(String line, int columns) {
        List<String> parts = new ArrayList<>();
        String rest = line.replace("\t", "    ");
        String part = Columns.cut(rest, columns);
        while (!part.isEmpty() && part.length() < rest.length()) {
            int end = part.length();
            int space = rest.lastIndexOf(' ', end);
            int cut = space > 0 ? space : end;
            parts.add(rest.substring(0, cut));
            rest = rest.substring(cut).stripLeading();
            part = Columns.cut(rest, columns);
        }
        parts.add(part);
        return parts;
    }
}

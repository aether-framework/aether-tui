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
            boolean indent =
                    rest.substring(0, Math.max(0, space)).isBlank();
            int cut = indent ? end : space;
            parts.add(rest.substring(0, cut));
            rest = rest.substring(cut).stripLeading();
            if (rest.isEmpty()) {
                return parts;
            }
            part = Columns.cut(rest, columns);
        }
        parts.add(part);
        return parts;
    }
}

public static void main(String[] args) throws IOException {
    System.out.print("Show finished tasks too? y / n ");
    System.out.flush();
    try (Terminal terminal = Terminal.open()) {
        System.out.println(confirm(terminal) ? "yes" : "no");
    }
}

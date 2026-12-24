public static void main(String[] args) throws IOException {
    System.out.print("Delete all finished tasks? y / n ");
    System.out.flush();
    try (Terminal terminal = Terminal.open()) {
        System.out.println(confirm(terminal) ? "yes" : "no");
    }
}

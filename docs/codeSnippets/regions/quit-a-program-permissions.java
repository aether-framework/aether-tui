static void writePrivate(Path link, List<String> titles)
        throws IOException {
    Path file = link.toRealPath();
    Path next = file.resolveSibling(file.getFileName() + ".new");
    Files.deleteIfExists(next);
    Files.createFile(next, PosixFilePermissions.asFileAttribute(
            Files.getPosixFilePermissions(file)));
    Files.write(next, titles);
    Files.move(next, file, StandardCopyOption.ATOMIC_MOVE);
}

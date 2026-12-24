static void watch(Path file, EventLoop loop) {
    Path folder = file.toAbsolutePath().getParent();
    try (WatchService watcher = folder.getFileSystem().newWatchService()) {
        folder.register(watcher,
                StandardWatchEventKinds.ENTRY_CREATE,
                StandardWatchEventKinds.ENTRY_MODIFY);
        boolean open = loop.post(new FileChanged());
        while (open) {
            WatchKey key = watcher.take();
            key.pollEvents();
            key.reset();
            open = loop.post(new FileChanged());
        }
    } catch (IOException e) {
        loop.post(new WatchFailed(e));
    } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
    }
}

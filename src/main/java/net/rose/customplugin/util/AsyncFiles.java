package net.rose.customPlugin.util;

import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Disk writes off the main thread. Callers turn their data into a string on the main thread (so nothing is read
 * while it changes) and hand it over here. One thread does everything in the order it was asked, so an older save
 * never lands on top of a newer one. Files are written beside the target and moved into place, so a crash mid-write
 * leaves the old file whole.
 */
public final class AsyncFiles {

    private static final int FLUSH_SECONDS = 30;
    private static ExecutorService writer;

    private AsyncFiles() {
    }

    public static void write(Plugin plugin, File file, String contents) {
        write(plugin, file, contents, () -> { });
    }

    /** {@code onFail} runs on the writing thread. */
    public static void write(Plugin plugin, File file, String contents, Runnable onFail) {
        writer().execute(() -> {
            try {
                store(file.toPath().toAbsolutePath(), contents);
            } catch (IOException e) {
                plugin.getLogger().severe("Could not save " + file.getName() + ": " + e);
                onFail.run();
            }
        });
    }

    /** Deletes in turn with the writes, so a save still waiting cannot bring the file back. */
    public static void delete(Plugin plugin, File file) {
        writer().execute(() -> {
            try {
                Files.deleteIfExists(file.toPath());
            } catch (IOException e) {
                plugin.getLogger().warning("Could not delete " + file.getName() + ": " + e);
            }
        });
    }

    /** Waits for everything queued so far. Call before reading back a file that is saved through here. */
    public static void flush() {
        ExecutorService current;
        synchronized (AsyncFiles.class) {
            current = writer;
        }
        if (current == null || current.isShutdown()) return;
        try {
            current.submit(() -> { }).get(FLUSH_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException e) {
            java.util.logging.Logger.getLogger("CustomPlugin").warning("Files are still being saved: " + e);
        }
    }

    /** Finishes every queued write. Call last on plugin disable. */
    public static void shutdown() {
        flush();
        synchronized (AsyncFiles.class) {
            if (writer != null) writer.shutdown();
            writer = null;
        }
    }

    private static synchronized ExecutorService writer() {
        if (writer == null) writer = Executors.newSingleThreadExecutor(task -> new Thread(task, "CustomPlugin-files"));
        return writer;
    }

    private static void store(Path target, String contents) throws IOException {
        Files.createDirectories(target.getParent());
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        Files.writeString(temp, contents, StandardCharsets.UTF_8);
        try {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}

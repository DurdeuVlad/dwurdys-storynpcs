package com.storynpcs.yaml;

import com.storynpcs.history.FileHistory;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;

/**
 * Lifecycle-owned in-process mutexes paired with the on-disk definition locks, and the earlier
 * versions of the files written under them.
 */
public final class DefinitionWriteCoordinator {
    private static final long LOCAL_LOCK_TIMEOUT_MILLIS = TimeUnit.SECONDS.toMillis(10);

    private final ConcurrentHashMap<Path, ReentrantLock> localLocksByDirectory = new ConcurrentHashMap<>();

    /** A file that is put back as it once was, instead of being written from its definition. */
    record EarlierFile(Path file, byte[] content) {}

    private final ThreadLocal<EarlierFile> earlierFile = new ThreadLocal<>();
    private volatile FileHistory history;

    /** The earlier versions of the files in this world; null keeps none. */
    public void setHistory(FileHistory history) { this.history = history; }

    public FileHistory history() { return history; }

    /**
     * Saves a definition with exactly this content, so that comments and the order of the lines
     * survive. {@code save} does the usual checks and writes no other definition.
     *
     * @param file where it goes when no file has this definition now
     */
    public <T> T writingEarlierFile(Path file, byte[] content, Supplier<T> save) {
        earlierFile.set(new EarlierFile(file, content));
        try {
            return save.get();
        } finally {
            earlierFile.remove();
        }
    }

    EarlierFile earlierFile() { return earlierFile.get(); }

    DefinitionWriteLock acquire(Path definitionDirectory) throws IOException {
        Path realDirectory = definitionDirectory.toRealPath();
        ReentrantLock localLock = localLocksByDirectory.computeIfAbsent(realDirectory, ignored -> new ReentrantLock());
        try {
            if (!localLock.tryLock(LOCAL_LOCK_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) {
                throw new IOException("Timed out waiting for in-process definition lock: " + realDirectory);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while waiting for in-process definition lock: " + realDirectory, e);
        }

        try {
            return DefinitionWriteLock.acquire(realDirectory, localLock);
        } catch (IOException | RuntimeException failure) {
            localLock.unlock();
            throw failure;
        }
    }
}

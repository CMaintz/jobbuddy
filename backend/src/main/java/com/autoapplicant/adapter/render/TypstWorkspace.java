package com.autoapplicant.adapter.render;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A fresh directory per render, deleted on close. Typst may only read inside {@link #root()},
 * which holds the template, its data and any staged images; outputs and diagnostics are written
 * beside it so a template cannot read them back.
 */
final class TypstWorkspace implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(TypstWorkspace.class);

    static final String MAIN_FILE = "main.typ";
    static final String DATA_FILE = "data.json";

    /**
     * How long close keeps retrying. On Windows a file stays undeletable while any handle is
     * open on it (a just-killed Typst, a virus scanner), and a directory while it still holds
     * such a file, so a single pass can leave the user's CV behind in the temp directory.
     */
    private static final Duration DELETE_RETRY = Duration.ofSeconds(2);
    private static final Duration RETRY_PAUSE = Duration.ofMillis(50);

    private final Path dir;

    private TypstWorkspace(Path dir) {
        this.dir = dir;
    }

    /** A workspace under the system temp directory. */
    static TypstWorkspace create() throws IOException {
        return create(Path.of(System.getProperty("java.io.tmpdir")));
    }

    /** A workspace in a new directory under {@code parent}, which must exist. */
    static TypstWorkspace create(Path parent) throws IOException {
        Path dir = Files.createTempDirectory(parent, "typst-render-");
        Files.createDirectory(dir.resolve("root"));
        Files.createDirectory(dir.resolve("out"));
        return new TypstWorkspace(dir);
    }

    Path root() {
        return dir.resolve("root");
    }

    Path mainFile() {
        return root().resolve(MAIN_FILE);
    }

    Path dataFile() {
        return root().resolve(DATA_FILE);
    }

    Path outputDir() {
        return dir.resolve("out");
    }

    Path diagnosticsFile() {
        return dir.resolve("diagnostics.txt");
    }

    /**
     * Deletes the whole workspace, retrying briefly while a file is still held open. A leftover
     * file is logged, never thrown, so it cannot mask a render error.
     */
    @Override
    public void close() {
        long deadline = System.nanoTime() + DELETE_RETRY.toNanos();
        Exception failure = deleteAll();
        while (failure != null && System.nanoTime() < deadline && pause()) {
            failure = deleteAll();
        }
        if (failure != null) {
            log.warn("Could not delete Typst workspace {}: {}", dir, failure.toString());
        }
    }

    /** One pass over the tree; returns the last failure, or null once the workspace is gone. */
    private Exception deleteAll() {
        if (!Files.exists(dir)) return null;
        try {
            return deleteEach(deepestFirst());
        } catch (IOException | UncheckedIOException e) {
            return e;
        }
    }

    private List<Path> deepestFirst() throws IOException {
        try (Stream<Path> files = Files.walk(dir)) {
            return files.sorted(Comparator.reverseOrder()).toList();
        }
    }

    /** Keeps going past a file it cannot delete, so one held file does not keep the rest. */
    private static IOException deleteEach(List<Path> paths) {
        IOException failure = null;
        for (Path path : paths) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException e) {
                failure = e;
            }
        }
        return failure;
    }

    private static boolean pause() {
        try {
            Thread.sleep(RETRY_PAUSE.toMillis());
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}

package com.poker.holdem.table.bots.model;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Optional;

/** Where published models come from (GitHub releases; tests use their own). */
public interface ModelReleases {

    /** A published model: its tag and when it was published. */
    record Release(String tag, Instant publishedAt) {}

    /** The newest published model, if any. */
    Optional<Release> latest() throws IOException, InterruptedException;

    /**
     * Downloads a release's {@code model.onnx} into {@code dir}, and its {@code training.json} and
     * {@code acceptance.json} if it has them.
     */
    void download(Release release, Path dir) throws IOException, InterruptedException;
}

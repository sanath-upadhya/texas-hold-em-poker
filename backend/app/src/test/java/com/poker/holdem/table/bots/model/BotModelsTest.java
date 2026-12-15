package com.poker.holdem.table.bots.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.poker.holdem.support.MutableClock;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Each server finds the newest model release, downloads it once into its models folder, loads it
 * and keeps the two newest; a broken file leaves the model it had.
 */
class BotModelsTest {

    private static final Path TINY = Path.of("..", "..", "training", "fixtures", "tiny-model.onnx");
    private static final String ACCEPTANCE = """
            {"matches": [
              {"name": "Heads-up against Hard", "modelBbPer100": 8.1, "hands": 100000},
              {"name": "Six-handed against five Hard bots", "modelBbPer100": 5.4, "hands": 100000}]}""";

    @TempDir Path dir;

    /** Releases the test publishes; a download copies the tiny model (or junk) with its reports. */
    private final class FakeReleases implements ModelReleases {
        Release latest;
        boolean junk;
        final List<String> downloads = new ArrayList<>();

        @Override
        public Optional<Release> latest() {
            return Optional.ofNullable(latest);
        }

        @Override
        public void download(Release release, Path into) throws IOException {
            downloads.add(release.tag());
            if (junk) {
                Files.writeString(into.resolve("model.onnx"), "not a model");
            } else {
                Files.copy(TINY, into.resolve("model.onnx"));
            }
            Files.writeString(into.resolve("training.json"), "{\"hands\": 6100000}");
            Files.writeString(into.resolve("acceptance.json"), ACCEPTANCE);
        }
    }

    private final FakeReleases releases = new FakeReleases();

    private BotModels models() {
        ModelProperties props = new ModelProperties(true, null, null, dir, null, null);
        return new BotModels(props, releases, null, Clock.systemUTC(), "node-a");
    }

    private void publish(int version) {
        releases.latest = new ModelReleases.Release("bot-model-v" + version, Instant.parse("2026-12-02T10:00:00Z"));
    }

    @Test
    void downloadsTheNewestReleaseOnceAndKeepsTheTwoNewest() throws Exception {
        BotModels models = models();
        models.check();
        assertThat(models.current()).isEmpty();

        publish(1);
        models.check();
        ModelInfo info = models.current().orElseThrow().info();
        assertThat(info.version()).isEqualTo(1);
        assertThat(info.publishedAt()).isEqualTo(Instant.parse("2026-12-02T10:00:00Z"));
        assertThat(info.selfPlayHands()).isEqualTo(6_100_000L);
        assertThat(info.headsUpBbPer100()).isEqualTo(8.1);
        assertThat(info.sixHandedBbPer100()).isEqualTo(5.4);
        assertThat(info.testHands()).isEqualTo(200_000);

        models.check(); // nothing newer
        publish(2);
        models.check();
        publish(3);
        models.check();
        assertThat(releases.downloads).containsExactly("bot-model-v1", "bot-model-v2", "bot-model-v3");
        assertThat(models.current().orElseThrow().info().version()).isEqualTo(3);
        assertThat(folders()).containsExactly("bot-model-v2", "bot-model-v3");
        assertThat(models.error()).isNull();
    }

    @Test
    void aRestartLoadsTheDownloadedModelWithoutAsking() throws Exception {
        publish(4);
        models().check();
        releases.latest = null;

        BotModels restarted = models();
        restarted.loadDownloaded();
        assertThat(restarted.current().orElseThrow().info().version()).isEqualTo(4);
        assertThat(restarted.current().orElseThrow().info().headsUpBbPer100()).isEqualTo(8.1);
    }

    @Test
    void aBrokenModelIsReportedAndTheOldOneKeepsPlaying() throws Exception {
        BotModels models = models();
        publish(1);
        models.check();
        releases.junk = true;
        publish(2);
        models.check();
        assertThat(models.current().orElseThrow().info().version()).isEqualTo(1);
        assertThat(models.error()).startsWith("Model bot-model-v2 didn't load");
    }

    @Test
    void fallbacksAreCountedForTheLast24Hours() {
        MutableClock clock = new MutableClock();
        BotModels.FallbackCount count = new BotModels.FallbackCount(clock);
        count.add();
        count.add();
        clock.advance(Duration.ofHours(23));
        assertThat(count.add()).isEqualTo(3);
        clock.advance(Duration.ofHours(1));
        assertThat(count.last24h()).isEqualTo(1);
        clock.advance(Duration.ofHours(24));
        assertThat(count.last24h()).isZero();
    }

    private List<String> folders() throws IOException {
        try (Stream<Path> all = Files.list(dir)) {
            return all.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }
}

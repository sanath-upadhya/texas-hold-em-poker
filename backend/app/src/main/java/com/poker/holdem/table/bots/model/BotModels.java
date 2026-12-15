package com.poker.holdem.table.bots.model;

import com.poker.holdem.metrics.AppMetrics;
import com.poker.holdem.table.ClusterProperties;
import com.poker.holdem.table.practice.BotDifficulty;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The trained model this server's bots play with ("Model" in Admin › Bots). At startup it loads
 * the newest model already downloaded ({@code dir}), then every {@code check-interval} asks for
 * the newest release ({@link ModelReleases}) and downloads and loads it if it's newer. A model
 * built for other features, or one that fails to load, is skipped and the one before stays. With
 * none loaded, Model bots play Tuned. Each server writes what it has to {@code bot_model_nodes}.
 */
@Service
@EnableConfigurationProperties(ModelProperties.class)
public class BotModels implements ModelBotPolicy.Fallbacks {

    private static final Logger log = LoggerFactory.getLogger(BotModels.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** How long a replaced model stays open for hands that started with it. */
    private static final Duration CLOSE_REPLACED_AFTER = Duration.ofMinutes(2);
    private static final Duration STATUS_INTERVAL = Duration.ofMinutes(1);
    private static final int KEEP_DOWNLOADED = 2;

    private final ModelProperties props;
    private final ModelReleases releases;
    private final JdbcClient jdbc;
    private final Clock clock;
    private final String nodeId;
    private final AtomicReference<BotModel> current = new AtomicReference<>();
    private final FallbackCount fallbacks;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().name("bot-models").daemon().factory());
    private volatile String error;
    private volatile Instant errorAt;
    private volatile Instant loadedAt;

    @Autowired
    public BotModels(ModelProperties props, JdbcClient jdbc, Clock clock, ClusterProperties cluster) {
        this(props, new GitHubModelReleases(props), jdbc, clock, cluster.nodeId());
    }

    BotModels(ModelProperties props, ModelReleases releases, JdbcClient jdbc, Clock clock, String nodeId) {
        this.props = props;
        this.releases = releases;
        this.jdbc = jdbc;
        this.clock = clock;
        this.nodeId = nodeId;
        this.fallbacks = new FallbackCount(clock);
    }

    public ModelProperties properties() {
        return props;
    }

    /** The last thing that went wrong finding, downloading or loading a model, null if none since. */
    String error() {
        return error;
    }

    /** The model bots play now, if one is loaded. */
    public Optional<BotModel> current() {
        return Optional.ofNullable(current.get());
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        if (!props.enabled()) {
            log.info("Bot models off: node={}", nodeId);
            return;
        }
        scheduler.execute(this::loadDownloaded);
        scheduler.scheduleWithFixedDelay(this::checkQuietly, 5_000, props.checkInterval().toMillis(),
                TimeUnit.MILLISECONDS);
        scheduler.scheduleWithFixedDelay(this::writeStatusQuietly, STATUS_INTERVAL.toMillis(),
                STATUS_INTERVAL.toMillis(), TimeUnit.MILLISECONDS);
    }

    @EventListener(ContextClosedEvent.class)
    public void stop() {
        scheduler.shutdownNow();
    }

    @Override
    public void fellBack(BotDifficulty difficulty, String why) {
        long n = fallbacks.add();
        AppMetrics.botModelFallback(difficulty.name());
        if (n == 1 || n % 1000 == 0) {
            log.warn("Bot model fell back to rules: node={} difficulty={} why={} last24h={}", nodeId, difficulty,
                    why, n);
        }
    }

    /**
     * Loads the newest model in {@code dir} that this server can use, if any (at startup: no
     * download needed). One built for other features is skipped.
     */
    void loadDownloaded() {
        try {
            for (Path dir : downloaded()) {
                load(dir, null);
                if (current.get() != null) {
                    break;
                }
            }
        } catch (RuntimeException | IOException e) {
            failed("Loading the downloaded model failed: " + e.getMessage());
        }
        writeStatusQuietly();
    }

    /** Asks for the newest release and loads it if it's newer than the model loaded now. */
    public void check() throws IOException, InterruptedException {
        Optional<ModelReleases.Release> latest = releases.latest();
        if (latest.isEmpty()) {
            return;
        }
        ModelReleases.Release release = latest.get();
        int version = ModelInfo.versionOf(release.tag());
        BotModel now = current.get();
        if (now != null && now.info().version() >= version) {
            return;
        }
        Path target = props.dir().resolve(release.tag());
        if (!Files.exists(target.resolve("model.onnx"))) {
            Files.createDirectories(props.dir());
            Path tmp = Files.createTempDirectory(props.dir(), ".download-");
            try {
                releases.download(release, tmp);
                try {
                    Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException e) {
                    if (!Files.exists(target.resolve("model.onnx"))) { // another server got there first otherwise
                        throw e;
                    }
                }
            } finally {
                deleteQuietly(tmp);
            }
            log.info("Bot model downloaded: node={} tag={}", nodeId, release.tag());
        }
        load(target, release.publishedAt());
        pruneDownloads();
    }

    private void checkQuietly() {
        try {
            check();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            failed("Getting the newest model failed: " + e.getMessage());
        }
        writeStatusQuietly();
    }

    private void load(Path dir, Instant publishedAt) throws IOException {
        String tag = dir.getFileName().toString();
        ModelInfo info = info(dir, tag, publishedAt);
        BotModel model;
        try {
            model = BotModel.load(dir.resolve("model.onnx"), info);
        } catch (Exception e) {
            failed("Model " + tag + " didn't load: " + e.getMessage());
            return;
        }
        BotModel old = current.getAndSet(model);
        loadedAt = clock.instant();
        error = null;
        errorAt = null;
        log.info("Bot model loaded: node={} tag={} headsUp={} sixHanded={}", nodeId, tag, info.headsUpBbPer100(),
                info.sixHandedBbPer100());
        if (old != null) {
            scheduler.schedule(() -> closeQuietly(old), CLOSE_REPLACED_AFTER.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    /** What the release's reports say about the model. */
    static ModelInfo info(Path dir, String tag, Instant publishedAt) {
        Long selfPlay = null;
        Double headsUp = null;
        Double sixHanded = null;
        Integer testHands = null;
        try {
            Path training = dir.resolve("training.json");
            if (Files.exists(training)) {
                JsonNode t = JSON.readTree(Files.readString(training));
                selfPlay = t.has("hands") ? t.get("hands").asLong() : null;
            }
            Path acceptance = dir.resolve("acceptance.json");
            if (Files.exists(acceptance)) {
                JsonNode a = JSON.readTree(Files.readString(acceptance));
                int total = 0;
                for (JsonNode m : a.path("matches")) {
                    String name = m.path("name").asString("");
                    double bb = m.path("modelBbPer100").asDouble();
                    if (name.startsWith("Heads-up")) {
                        headsUp = bb;
                    } else if (name.startsWith("Six-handed")) {
                        sixHanded = bb;
                    }
                    total += m.path("hands").asInt();
                }
                testHands = total == 0 ? null : total;
            }
            if (publishedAt == null) {
                publishedAt = Files.getLastModifiedTime(dir).toInstant();
            }
        } catch (IOException | RuntimeException e) {
            log.warn("Bot model reports unreadable: tag={} error={}", tag, e.toString());
        }
        return new ModelInfo(tag, ModelInfo.versionOf(tag), publishedAt, selfPlay, headsUp, sixHanded, testHands);
    }

    /** Downloaded models, newest first. */
    private List<Path> downloaded() throws IOException {
        if (!Files.isDirectory(props.dir())) {
            return List.of();
        }
        try (Stream<Path> dirs = Files.list(props.dir())) {
            return dirs.filter(d -> ModelInfo.versionOf(d.getFileName().toString()) >= 0)
                    .filter(d -> Files.exists(d.resolve("model.onnx")))
                    .sorted(Comparator.comparingInt((Path d) -> ModelInfo.versionOf(d.getFileName().toString()))
                            .reversed())
                    .toList();
        }
    }

    private void pruneDownloads() {
        try {
            List<Path> all = downloaded();
            for (Path old : all.subList(Math.min(KEEP_DOWNLOADED, all.size()), all.size())) {
                deleteQuietly(old);
            }
        } catch (IOException e) {
            log.debug("Bot model cleanup failed: {}", e.toString());
        }
    }

    private void failed(String why) {
        error = why;
        errorAt = clock.instant();
        log.warn("Bot model problem: node={} problem=\"{}\"", nodeId, why);
    }

    /** Writes this server's row in {@code bot_model_nodes}. */
    public void writeStatus() {
        BotModel model = current.get();
        String info = model == null ? null : JSON.writeValueAsString(model.info());
        jdbc.sql("""
                INSERT INTO bot_model_nodes (node_id, model_tag, loaded_at, info, error, error_at, fallbacks_24h, updated_at)
                VALUES (:node, :tag, :loadedAt, CAST(:info AS jsonb), :error, :errorAt, :fallbacks, :now)
                ON CONFLICT (node_id) DO UPDATE SET model_tag = :tag, loaded_at = :loadedAt, info = CAST(:info AS jsonb),
                    error = :error, error_at = :errorAt, fallbacks_24h = :fallbacks, updated_at = :now""")
                .param("node", nodeId)
                .param("tag", model == null ? null : model.info().tag())
                .param("loadedAt", ts(model == null ? null : loadedAt))
                .param("info", info)
                .param("error", error)
                .param("errorAt", ts(errorAt))
                .param("fallbacks", fallbacks.last24h())
                .param("now", ts(clock.instant()))
                .update();
    }

    private void writeStatusQuietly() {
        try {
            writeStatus();
        } catch (RuntimeException e) {
            log.debug("Bot model status not written: {}", e.toString());
        }
    }

    private static java.sql.Timestamp ts(Instant i) {
        return i == null ? null : java.sql.Timestamp.from(i);
    }

    private static void closeQuietly(BotModel model) {
        try {
            model.close();
        } catch (Exception e) {
            log.debug("Closing a replaced bot model failed: {}", e.toString());
        }
    }

    private static void deleteQuietly(Path path) {
        if (!Files.exists(path)) {
            return;
        }
        try (Stream<Path> all = Files.walk(path)) {
            List<Path> paths = new ArrayList<>(all.toList());
            paths.sort(Comparator.reverseOrder());
            for (Path p : paths) {
                Files.deleteIfExists(p);
            }
        } catch (IOException e) {
            log.debug("Couldn't delete {}: {}", path, e.toString());
        }
    }

    /** Fallbacks per hour for the last 24 hours. */
    static final class FallbackCount {
        private final Clock clock;
        private final long[] hours = new long[24];
        private final long[] stamps = new long[24];

        FallbackCount(Clock clock) {
            this.clock = clock;
        }

        synchronized long add() {
            long hour = clock.millis() / 3_600_000;
            int i = (int) (hour % 24);
            if (stamps[i] != hour) {
                stamps[i] = hour;
                hours[i] = 0;
            }
            hours[i]++;
            return last24h();
        }

        synchronized long last24h() {
            long hour = clock.millis() / 3_600_000;
            long sum = 0;
            for (int i = 0; i < 24; i++) {
                if (hour - stamps[i] < 24) {
                    sum += hours[i];
                }
            }
            return sum;
        }
    }
}

package com.poker.holdem.table.bots.model;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Models published as GitHub releases ({@code bot-model-v<run>}, by the "Train bot model"
 * workflow). The repository is public, so no token is needed: only HTTPS to api.github.com and
 * github.com. Pre-releases (the training progress) and drafts are skipped, and so are models built
 * for other features than this server's ({@link ModelFeatures#VERSION}): the workflow writes
 * "Feature version: N" in the release notes, and notes without it are version 1.
 */
public final class GitHubModelReleases implements ModelReleases {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Duration TIMEOUT = Duration.ofMinutes(2);
    private static final Pattern FEATURE_VERSION = Pattern.compile("Feature version: (\\d+)");

    private final ModelProperties props;
    private final HttpClient http = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            // Honours -Dhttps.proxyHost and friends where the server has to go through a proxy.
            .proxy(java.net.ProxySelector.getDefault())
            .connectTimeout(Duration.ofSeconds(20))
            .build();
    private final Map<String, Map<String, String>> assets = new HashMap<>();

    public GitHubModelReleases(ModelProperties props) {
        this.props = props;
    }

    @Override
    public Optional<Release> latest() throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(props.apiUrl() + "/repos/" + props.repository() + "/releases?per_page=100"))
                .header("Accept", "application/vnd.github+json")
                .header("User-Agent", "holdem-backend")
                .timeout(TIMEOUT)
                .GET().build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 404) {
            return Optional.empty(); // no release yet
        }
        if (response.statusCode() != 200) {
            throw new IOException("GitHub answered " + response.statusCode() + " for the releases");
        }
        Release best = null;
        for (JsonNode release : JSON.readTree(response.body())) {
            String tag = release.path("tag_name").asString("");
            if (release.path("draft").asBoolean() || release.path("prerelease").asBoolean()
                    || ModelInfo.versionOf(tag) < 0
                    || featureVersion(release.path("body").asString("")) != ModelFeatures.VERSION
                    || (best != null && ModelInfo.versionOf(tag) <= ModelInfo.versionOf(best.tag()))) {
                continue;
            }
            Map<String, String> urls = new HashMap<>();
            release.path("assets").forEach(a -> urls.put(a.path("name").asString(), a.path("browser_download_url").asString()));
            if (!urls.containsKey("model.onnx")) {
                continue;
            }
            synchronized (assets) {
                assets.put(tag, urls);
            }
            String published = release.path("published_at").asString(null);
            best = new Release(tag, published == null ? null : Instant.parse(published));
        }
        return Optional.ofNullable(best);
    }

    /** The features a release's model was built for, from its notes (1 when they don't say). */
    static int featureVersion(String notes) {
        Matcher m = FEATURE_VERSION.matcher(notes);
        return m.find() ? Integer.parseInt(m.group(1)) : 1;
    }

    @Override
    public void download(Release release, Path dir) throws IOException, InterruptedException {
        Map<String, String> urls;
        synchronized (assets) {
            urls = assets.get(release.tag());
        }
        if (urls == null) {
            throw new IOException("Unknown release " + release.tag());
        }
        for (String name : new String[] {"model.onnx", "training.json", "acceptance.json"}) {
            String url = urls.get(name);
            if (url == null) {
                continue;
            }
            HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                    .header("User-Agent", "holdem-backend")
                    .timeout(TIMEOUT)
                    .GET().build();
            HttpResponse<Path> response = http.send(request, HttpResponse.BodyHandlers.ofFile(dir.resolve(name)));
            if (response.statusCode() != 200) {
                Files.deleteIfExists(dir.resolve(name));
                throw new IOException("GitHub answered " + response.statusCode() + " for " + name);
            }
        }
    }
}

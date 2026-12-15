package com.poker.holdem.table.bots.model;

import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The bots' trained model, under {@code app.bot-learning.model}.
 *
 * @param enabled whether this server looks for a model at all (off: Model plays Tuned)
 * @param repository the GitHub repository whose releases publish models ({@code bot-model-v*})
 * @param apiUrl the GitHub API
 * @param dir where downloaded models are kept (a volume, so a restart doesn't download again)
 * @param checkInterval how often to look for a newer release
 * @param maxDecisionTime a model decision slower than this plays the rules bot's move instead
 */
@ConfigurationProperties("app.bot-learning.model")
public record ModelProperties(Boolean enabled, String repository, String apiUrl, Path dir, Duration checkInterval,
                              Duration maxDecisionTime) {

    public ModelProperties {
        enabled = enabled == null || enabled;
        repository = repository == null || repository.isBlank() ? "sanath-upadhya/texas-hold-em-poker" : repository;
        apiUrl = apiUrl == null || apiUrl.isBlank() ? "https://api.github.com" : apiUrl.replaceAll("/+$", "");
        dir = dir == null ? Path.of("bot-models") : dir;
        checkInterval = checkInterval == null ? Duration.ofHours(6) : checkInterval;
        maxDecisionTime = maxDecisionTime == null ? Duration.ofMillis(50) : maxDecisionTime;
        if (!repository.matches("[\\w.-]+/[\\w.-]+")) {
            throw new IllegalArgumentException("app.bot-learning.model.repository must be owner/name");
        }
        if (checkInterval.isNegative() || checkInterval.isZero() || maxDecisionTime.isNegative()
                || maxDecisionTime.isZero()) {
            throw new IllegalArgumentException("app.bot-learning.model: intervals must be positive");
        }
    }
}

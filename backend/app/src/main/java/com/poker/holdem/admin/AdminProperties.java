package com.poker.holdem.admin;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The admin console, under {@code app.admin}.
 *
 * @param maxChipAdjustment most chips one adjustment can add or remove
 */
@ConfigurationProperties("app.admin")
public record AdminProperties(Long maxChipAdjustment) {

    public AdminProperties {
        maxChipAdjustment = maxChipAdjustment == null ? 1_000_000L : maxChipAdjustment;
        if (maxChipAdjustment < 1) {
            throw new IllegalArgumentException("app.admin.max-chip-adjustment must be positive");
        }
    }
}

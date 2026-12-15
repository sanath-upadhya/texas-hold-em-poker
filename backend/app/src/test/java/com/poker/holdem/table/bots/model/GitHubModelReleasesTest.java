package com.poker.holdem.table.bots.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class GitHubModelReleasesTest {

    @Test
    void readsTheFeatureVersionFromTheReleaseNotes() {
        assertThat(GitHubModelReleases.featureVersion("Trained by run 1 from abc1234.\nFeature version: 2.\n"))
                .isEqualTo(2);
    }

    @Test
    void notesWithoutOneAreVersionOne() {
        assertThat(GitHubModelReleases.featureVersion("Trained by run 48176118980 from bfc2947.")).isEqualTo(1);
    }
}

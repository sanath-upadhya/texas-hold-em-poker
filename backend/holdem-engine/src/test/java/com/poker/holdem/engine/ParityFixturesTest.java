package com.poker.holdem.engine;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * The Python copy of the rules ({@code training/holdem}) is tested against fixtures made by the
 * real engine. If the engine's behaviour changes, this fails until the fixtures are made again:
 * {@code ./mvnw test -Dtest=ParityFixturesTest -Dparity.write=true}, then fix the Python copy
 * until {@code training}'s tests pass.
 */
class ParityFixturesTest {

    private static final Path DIR = Path.of("..", "..", "training", "fixtures");

    @Test
    void fixturesMatchTheEngine() throws IOException {
        check(ParityFixtures.ENGINE_FILE, ParityFixtures.engine());
        check(ParityFixtures.EVALUATOR_FILE, ParityFixtures.evaluator());
    }

    private static void check(String name, String expected) throws IOException {
        Path file = DIR.resolve(name);
        if (Boolean.getBoolean("parity.write")) {
            Files.createDirectories(DIR);
            Files.writeString(file, expected);
        }
        assertThat(file).as("Parity fixture %s; make it with -Dparity.write=true", name).exists();
        assertThat(Files.readString(file))
                .as("%s is out of date: run ./mvnw test -Dtest=ParityFixturesTest -Dparity.write=true", name)
                .isEqualTo(expected);
    }
}

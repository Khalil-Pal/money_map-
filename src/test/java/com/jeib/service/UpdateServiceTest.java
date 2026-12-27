package com.jeib.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.junit.jupiter.api.Test;

final class UpdateServiceTest {

    @Test
    void selectsTheStableVersionUsingNumericComparison() throws IOException {
        byte[] metadata = feed("0.1.10");

        assertEquals(Optional.of("0.1.10"), UpdateService.newerVersion(metadata, "0.1.2"));
        assertEquals(Optional.empty(), UpdateService.newerVersion(metadata, "0.1.10"));
        assertEquals(Optional.empty(), UpdateService.newerVersion(metadata, "0.2.0"));
    }

    @Test
    void rejectsPrereleaseAndIncompleteFeeds() {
        assertThrows(IOException.class, () -> UpdateService.newerVersion(feed("0.3.0-beta.1"), "0.1.2"));
        assertThrows(IOException.class, () -> UpdateService.newerVersion("{}".getBytes(StandardCharsets.UTF_8), "0.1.2"));
        assertThrows(IOException.class, () -> UpdateService.newerVersion(new byte[0], "0.1.2"));
    }

    private static byte[] feed(String version) {
        return ("""
                {
                  "dist-tags": {"latest": "%1$s", "beta": "0.4.0-beta.1"},
                  "versions": {"%1$s": {}, "0.4.0-beta.1": {}}
                }
                """).formatted(version).getBytes(StandardCharsets.UTF_8);
    }
}

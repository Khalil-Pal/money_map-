package com.jeib.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.math.BigInteger;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Reads the stable jDeploy feed and hands installation to its native Windows updater. */
public final class UpdateService {

    public static final String RELEASES = "https://github.com/Khalil-Pal/money_map-/releases";
    private static final URI FEED = URI.create(RELEASES + "/download/jdeploy/package-info.json");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern STABLE_VERSION = Pattern.compile("(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)");
    private static final int MAX_FEED_BYTES = 4 * 1024 * 1024;

    public record Available(String version, boolean canInstall) { }

    public Optional<Available> check() throws IOException {
        var connection = (HttpURLConnection) FEED.toURL().openConnection();
        connection.setConnectTimeout(8_000);
        connection.setReadTimeout(8_000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "Jeib/" + AppInfo.VERSION);
        try (var body = connection.getInputStream()) {
            byte[] metadata = body.readNBytes(MAX_FEED_BYTES + 1);
            if (metadata.length > MAX_FEED_BYTES) {
                throw new IOException("jDeploy feed exceeds the size limit");
            }
            return newerVersion(metadata, AppInfo.VERSION)
                    .map(version -> new Available(version, nativeLauncher().isPresent()));
        } finally {
            connection.disconnect();
        }
    }

    static Optional<String> newerVersion(byte[] metadata, String currentVersion) throws IOException {
        var feed = JSON.readTree(metadata);
        String latest = feed.path("dist-tags").path("latest").asText();
        if (!STABLE_VERSION.matcher(latest).matches() || !feed.path("versions").path(latest).isObject()) {
            throw new IOException("jDeploy feed has no valid stable release");
        }
        return compareVersions(latest, currentVersion) > 0 ? Optional.of(latest) : Optional.empty();
    }

    private static int compareVersions(String left, String right) {
        String[] leftParts = left.split("\\.");
        String[] rightParts = right.split("\\.");
        for (int i = 0; i < leftParts.length; i++) {
            int order = new BigInteger(leftParts[i]).compareTo(new BigInteger(rightParts[i]));
            if (order != 0) {
                return order;
            }
        }
        return 0;
    }

    public void installAndRestart() throws IOException, InterruptedException {
        Path launcher = nativeLauncher().orElseThrow(() -> new IOException("jDeploy launcher is unavailable"));
        // The Windows GUI executable also honors the native updater flag used by jDeploy's CLI.
        Process update = process(launcher, "--jdeploy:update").start();
        try {
            if (!update.waitFor(5, TimeUnit.MINUTES)) {
                throw new IOException("jDeploy update timed out");
            }
            if (update.exitValue() != 0) {
                throw new IOException("jDeploy update exited with code " + update.exitValue());
            }
        } finally {
            if (update.isAlive()) {
                update.destroy();
            }
        }
        process(launcher).start();
    }

    private static ProcessBuilder process(Path executable, String... arguments) {
        var command = new ArrayList<String>();
        command.add(executable.toString());
        command.addAll(List.of(arguments));
        return new ProcessBuilder(command)
                .directory(executable.getParent().toFile())
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD);
    }

    private static Optional<Path> nativeLauncher() {
        if (!"gui".equals(System.getProperty("jdeploy.mode"))) {
            return Optional.empty();
        }
        String path = System.getProperty("jdeploy.launcher.path", "");
        Path launcher = Path.of(path);
        if (!launcher.isAbsolute() || !Files.isRegularFile(launcher) ||
                !launcher.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".exe")) {
            return Optional.empty();
        }
        return Optional.of(launcher);
    }
}

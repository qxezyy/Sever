package ru.delivery.launcher;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Lets the Windows launcher stop each JVM through its normal shutdown hooks. */
public final class ShutdownAgent {
    private ShutdownAgent() {}

    public static void premain(String ignored) {
        Path stopFile = Path.of(required("delivery.launcher.stopFile"));
        String runId = required("delivery.launcher.runId");
        Path heartbeat = Path.of(required("delivery.launcher.heartbeat"));

        Thread watcher = new Thread(() -> {
            String lastHeartbeat = "";
            long lastSeen = System.nanoTime();
            while (true) {
                try {
                    String value = Files.readString(heartbeat, StandardCharsets.UTF_8);
                    if (!value.equals(lastHeartbeat)) {
                        lastHeartbeat = value;
                        lastSeen = System.nanoTime();
                    }
                } catch (IOException temporarilyUnavailable) { /* Allow a bounded grace period. */ }
                if (System.nanoTime() - lastSeen > 30_000_000_000L || requested(stopFile, runId)) {
                    System.out.println("Launcher requested shutdown; saving application data.");
                    System.exit(0);
                    return;
                }
                try {
                    Thread.sleep(250);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }, "delivery-launcher-watch");
        watcher.setDaemon(true);
        watcher.start();
    }

    private static String required(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing launcher setting: " + name);
        }
        return value;
    }

    private static boolean requested(Path path, String runId) {
        try {
            return Files.isRegularFile(path)
                    && Files.readString(path, StandardCharsets.UTF_8).trim().equals(runId);
        } catch (IOException temporarilyUnavailable) {
            return false;
        }
    }
}

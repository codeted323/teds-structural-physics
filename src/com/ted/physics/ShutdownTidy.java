package com.ted.physics;

import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Sable: Destructive writes a small "shutdown snapshot" into crash-reports/ every time the game closes. Crash
 * Assistant treats any new file there as a crash and pops up on every normal quit. This waits for that snapshot to be
 * written, then moves it to logs/sable-destructive/ (kept, just not where crash reports go).
 */
final class ShutdownTidy {
    private ShutdownTidy() {}

    static void install() {
        Runtime.getRuntime().addShutdownHook(new Thread(ShutdownTidy::run, "tedphysics-shutdown-tidy"));
    }

    private static void run() {
        try {
            for (Thread t : Thread.getAllStackTraces().keySet()) {
                if (t != Thread.currentThread() && t.getName().startsWith("sable-destructive-shutdown")) t.join(4000);
            }
            Thread.sleep(150);
            Path game = FMLPaths.GAMEDIR.get();
            Path reports = game.resolve("crash-reports");
            if (!Files.isDirectory(reports)) return;
            Path dest = game.resolve("logs").resolve("sable-destructive");
            try (var files = Files.list(reports)) {
                for (Path f : files.filter(f -> f.getFileName().toString().startsWith("sable-destructive-shutdown")).toList()) {
                    Files.createDirectories(dest);
                    Files.move(f, dest.resolve(f.getFileName()), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (Throwable ignored) {
        }
    }
}

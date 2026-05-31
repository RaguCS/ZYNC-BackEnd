///usr/bin/env java --enable-preview --source 25 "$0" "$@"; exit $?
// ╔══════════════════════════════════════════════════════════════════════════╗
// ║  ZYNC Backend — Java Entry Point                                        ║
// ║                                                                          ║
// ║  Run:   java ZyncDevRunner.java                                         ║
// ║         (or just ./ZyncDevRunner.java on macOS — shebang handles it)    ║
// ║                                                                          ║
// ║  On start:  launches start-dev.sh (Colima → Docker → all services)      ║
// ║  On stop:   Ctrl+C or IDE stop → runs start-dev.sh --stop               ║
// ║             (services reversed → Docker Compose down → Colima stop)      ║
// ║                                                                          ║
// ║  Requires: JDK 25+, zsh, start-dev.sh in the same directory             ║
// ╚══════════════════════════════════════════════════════════════════════════╝

import java.io.*;
import java.nio.file.*;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.atomic.AtomicBoolean;

public class ZyncDevRunner {

    // ANSI colors for console output
    private static final String CYAN   = "\033[0;36m";
    private static final String GREEN  = "\033[0;32m";
    private static final String RED    = "\033[0;31m";
    private static final String YELLOW = "\033[1;33m";
    private static final String BOLD   = "\033[1m";
    private static final String NC     = "\033[0m";

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private static final AtomicBoolean shutdownTriggered = new AtomicBoolean(false);

    public static void main(String[] args) throws Exception {
        Path projectRoot = resolveProjectRoot();
        Path script = projectRoot.resolve("start-dev.sh");

        if (!Files.isExecutable(script)) {
            System.err.println(RED + "✗ start-dev.sh not found or not executable at: " + script + NC);
            System.err.println("  Run: chmod +x start-dev.sh");
            System.exit(1);
        }

        banner();

        // ── Register shutdown hook FIRST — runs on Ctrl+C, IDE stop, SIGTERM ──
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            if (shutdownTriggered.compareAndSet(false, true)) {
                shutdown(script, projectRoot);
            }
        }, "zync-shutdown-hook"));

        // ── Start everything ──
        log("Starting ZYNC Backend...");
        log("Project root: " + projectRoot);
        System.out.println();

        int exitCode = runScript(script, projectRoot);

        if (exitCode != 0) {
            log(RED + "Start script exited with code " + exitCode + NC);
            log(YELLOW + "Check logs/ directory for service-level errors" + NC);
        }

        // ── Keep alive — wait for Ctrl+C / IDE stop ──
        log(GREEN + "ZYNC Backend is running. Press Ctrl+C to stop everything." + NC);
        System.out.println();

        // Block the main thread. Shutdown hook handles teardown.
        // Using a simple loop so the JVM stays alive and responsive to signals.
        try {
            while (!shutdownTriggered.get()) {
                //noinspection BusyWait
                Thread.sleep(1000);
            }
        } catch (InterruptedException e) {
            // Ctrl+C or IDE stop — shutdown hook will fire
            Thread.currentThread().interrupt();
        }
    }

    // ────────────────────────────────────────────────────────
    //  Startup
    // ────────────────────────────────────────────────────────

    private static int runScript(Path script, Path workDir) {
        try {
            ProcessBuilder pb = new ProcessBuilder("zsh", script.toString())
                    .directory(workDir.toFile())
                    .inheritIO();

            // Ensure child process can find tools installed via Homebrew
            var env = pb.environment();
            String path = env.getOrDefault("PATH", "");
            if (!path.contains("/opt/homebrew/bin")) {
                env.put("PATH", "/opt/homebrew/bin:/opt/homebrew/sbin:" + path);
            }

            Process process = pb.start();
            return process.waitFor();
        } catch (Exception e) {
            log(RED + "Failed to run start-dev.sh: " + e.getMessage() + NC);
            return 1;
        }
    }

    // ────────────────────────────────────────────────────────
    //  Shutdown (reverse order)
    // ────────────────────────────────────────────────────────

    private static void shutdown(Path script, Path workDir) {
        System.out.println();
        System.out.println(YELLOW + "═══════════════════════════════════════════════════" + NC);
        System.out.println(YELLOW + "  Shutting down ZYNC Backend..." + NC);
        System.out.println(YELLOW + "═══════════════════════════════════════════════════" + NC);
        System.out.println();

        try {
            ProcessBuilder pb = new ProcessBuilder("zsh", script.toString(), "--stop")
                    .directory(workDir.toFile())
                    .inheritIO();

            var env = pb.environment();
            String path = env.getOrDefault("PATH", "");
            if (!path.contains("/opt/homebrew/bin")) {
                env.put("PATH", "/opt/homebrew/bin:/opt/homebrew/sbin:" + path);
            }

            Process process = pb.start();
            boolean finished = process.waitFor(180, java.util.concurrent.TimeUnit.SECONDS);

            if (!finished) {
                log(RED + "Shutdown timed out after 180s — force killing" + NC);
                process.destroyForcibly();
            } else if (process.exitValue() == 0) {
                log(GREEN + "✅ ZYNC Backend fully stopped." + NC);
            } else {
                log(YELLOW + "Shutdown script exited with code " + process.exitValue() + NC);
            }
        } catch (Exception e) {
            log(RED + "Shutdown error: " + e.getMessage() + NC);
        }
    }

    // ────────────────────────────────────────────────────────
    //  Helpers
    // ────────────────────────────────────────────────────────

    private static Path resolveProjectRoot() {
        // Try to resolve from the location of this source file
        // When run via `java ZyncDevRunner.java`, CWD is typically the project root
        Path cwd = Path.of(System.getProperty("user.dir"));

        // Verify we're in the right directory
        if (Files.exists(cwd.resolve("start-dev.sh")) && Files.exists(cwd.resolve("pom.xml"))) {
            return cwd;
        }

        // Fallback: check if the source file is in a known location
        Path source = Path.of("ZyncDevRunner.java").toAbsolutePath().getParent();
        if (Files.exists(source.resolve("start-dev.sh"))) {
            return source;
        }

        // Last resort: use CWD
        return cwd;
    }

    private static void banner() {
        System.out.println();
        System.out.println(CYAN + "╔══════════════════════════════════════════════════╗" + NC);
        System.out.println(CYAN + "║" + NC + "  " + BOLD + "ZYNC Backend — Java Orchestrator" + NC + "               " + CYAN + "║" + NC);
        System.out.println(CYAN + "║" + NC + "  Run: starts everything                          " + CYAN + "║" + NC);
        System.out.println(CYAN + "║" + NC + "  Ctrl+C: stops everything (reverse order)        " + CYAN + "║" + NC);
        System.out.println(CYAN + "╚══════════════════════════════════════════════════╝" + NC);
        System.out.println();
    }

    private static void log(String message) {
        String time = LocalTime.now().format(TIME_FMT);
        System.out.println("  [" + CYAN + time + NC + "] " + message);
    }
}


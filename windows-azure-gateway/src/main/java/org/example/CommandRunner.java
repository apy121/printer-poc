package org.example;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.*;

/** Drains output concurrently so full pipes cannot defeat the command timeout. */
@Component
public class CommandRunner {
    private static final int MAX_OUTPUT_BYTES = 1024 * 1024;
    private final Duration timeout;

    public CommandRunner() {
        this(Duration.ofSeconds(30));
    }

    CommandRunner(Duration timeout) {
        this.timeout = timeout;
    }

    public String run(String... command) {
        Process process = null;
        ExecutorService reader = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "printer-command-output");
            thread.setDaemon(true);
            return thread;
        });
        try {
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            Process child = process;
            Future<String> output = reader.submit(() -> {
                try (var input = child.getInputStream(); var bytes = new ByteArrayOutputStream()) {
                    byte[] buffer = new byte[4096];
                    int count;
                    while ((count = input.read(buffer)) != -1) {
                        if (bytes.size() + count > MAX_OUTPUT_BYTES) {
                            child.destroyForcibly();
                            throw new IOException("Command output exceeded 1 MiB");
                        }
                        bytes.write(buffer, 0, count);
                    }
                    return bytes.toString(StandardCharsets.UTF_8);
                }
            });
            if (!process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS)) {
                throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Printer command timed out");
            }
            String result = output.get(1, TimeUnit.SECONDS);
            if (process.exitValue() != 0) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Printer command failed with exit code " + process.exitValue());
            }
            return result.trim();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Printer command interrupted", e);
        } catch (TimeoutException e) {
            throw new ResponseStatusException(HttpStatus.GATEWAY_TIMEOUT, "Printer command output timed out", e);
        } catch (IOException | ExecutionException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Unable to execute printer command", e);
        } finally {
            if (process != null) {
                try {
                    process.descendants().forEach(ProcessHandle::destroyForcibly);
                } catch (RuntimeException ignored) {
                    // Some restricted hosts cannot enumerate processes. Still stop the direct child.
                }
                if (process.isAlive()) {
                    process.destroyForcibly();
                }
                try {
                    process.getInputStream().close();
                    process.getOutputStream().close();
                    process.getErrorStream().close();
                } catch (IOException ignored) {
                    // The process may already have closed its streams.
                }
            }
            reader.shutdownNow();
        }
    }
}

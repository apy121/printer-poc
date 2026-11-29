package org.example;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** Bounded, in-memory submission history; never claims physical completion. */
@Component
public class PrintJobRegistry {
    public enum Status { SUBMITTING, SUBMITTED, FAILED }
    public record Job(String jobId, String printerName, PrintMode printMode, Status status,
                      Instant createdAt, Instant updatedAt, String error) { }

    private final Map<String, Job> jobs = new LinkedHashMap<>();
    private final Clock clock;
    private final int capacity;
    private final Duration retention;

    public PrintJobRegistry() {
        this(Clock.systemUTC(), 1000, Duration.ofHours(24));
    }

    PrintJobRegistry(Clock clock, int capacity, Duration retention) {
        this.clock = clock;
        this.capacity = capacity;
        this.retention = retention;
    }

    public synchronized Job begin(String printerName, PrintMode mode) {
        purge();
        if (jobs.size() >= capacity) {
            String oldestCompleted = jobs.values().stream()
                    .filter(job -> job.status() != Status.SUBMITTING)
                    .map(Job::jobId).findFirst().orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.SERVICE_UNAVAILABLE, "Too many active print submissions"));
            jobs.remove(oldestCompleted);
        }
        Instant now = clock.instant();
        Job job = new Job(UUID.randomUUID().toString(), printerName,
                mode == null ? PrintMode.AUTO : mode, Status.SUBMITTING, now, now, null);
        jobs.put(job.jobId(), job);
        return job;
    }

    public synchronized Job get(String id) {
        purge();
        Job job = jobs.get(id);
        if (job == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown or expired print job");
        }
        return job;
    }

    public synchronized void finish(String id, String error) {
        Job job = get(id);
        jobs.put(id, new Job(id, job.printerName(), job.printMode(),
                error == null ? Status.SUBMITTED : Status.FAILED, job.createdAt(), clock.instant(), error));
    }

    private void purge() {
        Instant cutoff = clock.instant().minus(retention);
        jobs.values().removeIf(job -> job.status() != Status.SUBMITTING && job.updatedAt().isBefore(cutoff));
    }
}

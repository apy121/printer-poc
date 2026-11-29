package org.example;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.*;

import static org.junit.jupiter.api.Assertions.*;

class PrintJobRegistryTest {
    @Test
    void tracksSubmissionAndFailureWithoutClaimingPhysicalCompletion() {
        PrintJobRegistry jobs = new PrintJobRegistry();
        var submitted = jobs.begin("Office", null);
        assertEquals(PrintMode.AUTO, submitted.printMode());
        assertEquals(PrintJobRegistry.Status.SUBMITTING, jobs.get(submitted.jobId()).status());
        jobs.finish(submitted.jobId(), null);
        assertEquals(PrintJobRegistry.Status.SUBMITTED, jobs.get(submitted.jobId()).status());
        var failed = jobs.begin("Office", PrintMode.STANDARD);
        jobs.finish(failed.jobId(), "spooler failed");
        assertEquals(PrintJobRegistry.Status.FAILED, jobs.get(failed.jobId()).status());
        assertEquals("spooler failed", jobs.get(failed.jobId()).error());
        assertNotEquals(submitted.jobId(), failed.jobId());
    }

    @Test
    void capacityEvictsCompletedJobsAndProtectsActiveSubmissions() {
        PrintJobRegistry jobs = new PrintJobRegistry(Clock.systemUTC(), 1, Duration.ofHours(24));
        var first = jobs.begin("Office", PrintMode.AUTO);
        assertEquals(503, assertThrows(ResponseStatusException.class,
                () -> jobs.begin("Office", PrintMode.AUTO)).getStatusCode().value());
        jobs.finish(first.jobId(), null);
        jobs.begin("Office", PrintMode.AUTO);
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> jobs.get(first.jobId())).getStatusCode().value());
    }

    @Test
    void expiresCompletedHistoryButKeepsActiveSubmissions() {
        MutableClock clock = new MutableClock();
        PrintJobRegistry jobs = new PrintJobRegistry(clock, 10, Duration.ofHours(24));
        var completed = jobs.begin("Office", PrintMode.AUTO);
        jobs.finish(completed.jobId(), null);
        var active = jobs.begin("Office", PrintMode.AUTO);
        clock.now = clock.now.plus(Duration.ofHours(25));
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> jobs.get(completed.jobId())).getStatusCode().value());
        assertEquals(PrintJobRegistry.Status.SUBMITTING, jobs.get(active.jobId()).status());
    }

    private static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-11-29T00:00:00Z");
        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
    }
}

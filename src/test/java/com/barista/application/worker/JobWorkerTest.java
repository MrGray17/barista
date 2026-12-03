package com.barista.application.worker;

import com.barista.job.Job;

import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.Map;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class JobWorkerTest {

    private final ClaimJob claimJob = mock(ClaimJob.class);
    private final ExecuteJob executeJob = mock(ExecuteJob.class);
    private final JobWorker jobWorker = new JobWorker(claimJob, executeJob);

    @Test
    void shouldReturnFalseWhenNoJobIsAvailable() {

        when(claimJob.claim()).thenReturn(Optional.empty());

        boolean result = jobWorker.runOnce();

        assertFalse(result);
        verify(claimJob).claim();
        verifyNoInteractions(executeJob);
    }

    @Test
    void shouldReturnTrueWhenJobIsAvailable() {
        Instant now = Instant.now();
        Job job = new Job("test.anything", Map.of(), now);
        job.start(now);
        when(claimJob.claim()).thenReturn(Optional.of(job));

        boolean result = jobWorker.runOnce();

        assertTrue(result);
        verify(claimJob).claim();
        verify(executeJob).execute(job);
    }

    @Test
    void shouldThrowWhenPostgreIsUnavailable() {
        RuntimeException exception = new RuntimeException();
        when(claimJob.claim()).thenThrow(exception);

        RuntimeException e = assertThrows(RuntimeException.class, () -> jobWorker.runOnce());
        assertSame(exception, e);
        verify(claimJob).claim();
        verifyNoInteractions(executeJob);
    }

    @Test
    void shouldPropagateExceptionWhenExecutionFails() {
        Instant now = Instant.parse("2026-12-01T12:00:00Z");

        Job job = new Job("test.anything", Map.of(), now);
        job.start(now);

        RuntimeException expectedException = new RuntimeException();

        when(claimJob.claim()).thenReturn(Optional.of(job));
        doThrow(expectedException).when(executeJob).execute(job);

        RuntimeException actualException = assertThrows(RuntimeException.class, () -> jobWorker.runOnce());

        assertSame(expectedException, actualException);

        verify(claimJob).claim();
        verify(executeJob).execute(job);
    }

}
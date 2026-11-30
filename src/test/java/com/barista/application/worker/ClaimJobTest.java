package com.barista.application.worker;

import com.barista.application.job.JobRepository;
import com.barista.job.Job;
import com.barista.job.JobStatus;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringBootTest
class ClaimJobTest {

    @Autowired
    private ClaimJob claimJob;

    @Autowired
    private JobRepository jobRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @MockitoBean
    private HandlerRegistry handlerRegistry;

    @Test
    void shouldClaimPendingJob() {

        String type = "test.claim." + UUID.randomUUID();

        when(handlerRegistry.supportedTypes())
                .thenReturn(Set.of(type));

        Job job = new Job(
                type,
                Map.of("message", "Hello"),
                Instant.now().minusSeconds(1));

        try {

            jobRepository.save(job);

            Optional<Job> result = claimJob.claim();

            assertTrue(result.isPresent());

            Job claimed = result.get();

            assertEquals(job.getId(), claimed.getId());
            assertEquals(JobStatus.RUNNING, claimed.getStatus());
            assertEquals(1, claimed.getAttempts());

            Job persisted = jobRepository.findById(job.getId())
                    .orElseThrow();

            assertEquals(job.getId(), persisted.getId());
            assertEquals(JobStatus.RUNNING, persisted.getStatus());
            assertEquals(1, persisted.getAttempts());

        } finally {

            jdbcTemplate.update(
                    "DELETE FROM jobs WHERE id = ?",
                    job.getId());
        }
    }

    @Test
    void shouldReturnEmptyWhenNoSupportedTypesExist() {

        JobRepository jobRepository = mock(JobRepository.class);

        HandlerRegistry handlerRegistry = mock(HandlerRegistry.class);

        Clock clock = Clock.fixed(
                Instant.parse("2026-11-30T12:00:00Z"),
                ZoneOffset.UTC);

        when(handlerRegistry.supportedTypes())
                .thenReturn(Set.of());

        ClaimJob claimJob = new ClaimJob(
                jobRepository,
                clock,
                handlerRegistry);

        Optional<Job> result = claimJob.claim();

        assertTrue(result.isEmpty());

        verify(handlerRegistry).supportedTypes();

        verifyNoInteractions(jobRepository);
    }

    @Test
    void shouldNotClaimJobsWithUnsupportedTypes() {
        String type = "email.send" + UUID.randomUUID();

        when(handlerRegistry.supportedTypes()).thenReturn(Set.of(type));

        Job job = new Job("message.print", Map.of("message", "hello"), Instant.now().minusSeconds(1));

        try {

            jobRepository.save(job);

            Optional<Job> result = claimJob.claim();

            Job persisted = jobRepository.findById(job.getId()).orElseThrow();

            assertTrue(result.isEmpty());
            assertEquals(job.getId(), persisted.getId());

        } finally {

            jdbcTemplate.update(
                    "DELETE FROM jobs WHERE id = ?",
                    job.getId());
        }
    }
}

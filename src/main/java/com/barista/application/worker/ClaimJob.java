package com.barista.application.worker;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.Set ;

import com.barista.application.job.JobRepository;
import com.barista.job.Job;

import org.springframework.transaction.annotation.Transactional;

public class ClaimJob {

    private final JobRepository jobRepository;
    private final Clock clock;
    private final HandlerRegistry handlerRegistry ;

    public ClaimJob(JobRepository jobRepository, Clock clock , HandlerRegistry handlerRegistry) {
        this.jobRepository = Objects.requireNonNull(jobRepository);
        this.clock = Objects.requireNonNull(clock);
        this.handlerRegistry = Objects.requireNonNull(handlerRegistry) ;
    }

    @Transactional
    public Optional<Job> claim() {

        Instant now = clock.instant();
        Set <String> supportedTypes = handlerRegistry.supportedTypes() ;

        if (supportedTypes.isEmpty()) {
            return Optional.empty();
        }

        Optional<Job> claimedJob = jobRepository.findAndLockNextJob(now , supportedTypes);

        if (claimedJob.isEmpty()) {
            return Optional.empty();
        }

        Job job = claimedJob.get();
        job.start(now);
        jobRepository.update(job);

        return claimedJob;
    }
}
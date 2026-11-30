package com.barista.application.job;

import com.barista.job.Job;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.Set;

public interface JobRepository {

    void save(Job job);

    Optional<Job> findById(UUID id);

    Optional <Job> findAndLockNextJob (Instant now , Set <String> supportedTypes) ;

    void update (Job job) ;

}

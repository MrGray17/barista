package com.barista.application.worker;

import com.barista.job.Job;

import java.util.Objects;
import java.util.Optional;

public class JobWorker {

    private final ClaimJob claimJob;
    private final ExecuteJob executeJob;

    public JobWorker(ClaimJob claimJob, ExecuteJob executeJob) {
        this.claimJob = Objects.requireNonNull(claimJob);
        this.executeJob = Objects.requireNonNull(executeJob);
    }

    public boolean runOnce() {

        Optional<Job> job = claimJob.claim();
        if (job.isEmpty()) {
            return false;
        }
        executeJob.execute(job.get());
        return true;

    }
}
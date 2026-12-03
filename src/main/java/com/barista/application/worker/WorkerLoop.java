package com.barista.application.worker;

import java.util.Objects;

import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.transaction.CannotCreateTransactionException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class WorkerLoop implements Runnable {

    private final JobWorker jobWorker;
    private final long idleDelayMillis;
    private final long failureDelayMillis;

    private static final Logger logger = LoggerFactory.getLogger(WorkerLoop.class);

    public WorkerLoop(JobWorker jobWorker,
            long idleDelayMillis,
            long failureDelayMillis) {

        this.jobWorker = Objects.requireNonNull(jobWorker);

        if (idleDelayMillis <= 0) {
            throw new IllegalArgumentException(
                    "The idle sleep delay must be strictly positive");
        }

        this.idleDelayMillis = idleDelayMillis;

        if (failureDelayMillis <= 0) {
            throw new IllegalArgumentException(
                    "The failure sleep delay must be strictly positive");
        }
        this.failureDelayMillis = failureDelayMillis;
    }

    private void sleep(long delayMillis) {
        try {
            Thread.sleep(delayMillis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void run() {
        while (!Thread.currentThread().isInterrupted()) {
            try {
                boolean result = jobWorker.runOnce();

                if (!result) {
                    sleep(idleDelayMillis);
                }
            } catch (CannotGetJdbcConnectionException | CannotCreateTransactionException e) {
                logger.warn("Database operation failed. Retrying in {} ms", failureDelayMillis, e);
                sleep(failureDelayMillis);
            }
        }
    }
}
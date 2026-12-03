package com.barista.application.worker;

import java.util.Objects;
import java.util.List;
import java.util.ArrayList;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class WorkerManager {

    private final JobWorker jobWorker;
    private final int workerCount;
    private final long idleDelayMillis;
    private final long failureDelayMillis;
    private final List<Thread> threads = new ArrayList<>();

    private static final Logger logger = LoggerFactory.getLogger(WorkerManager.class);

    public WorkerManager(JobWorker jobWorker,
            int workerCount,
            long idleDelayMillis,
            long failureDelayMillis) {

        this.jobWorker = Objects.requireNonNull(jobWorker);

        if (workerCount <= 0) {
            throw new IllegalArgumentException(
                    "Worker count must be strictly positive");
        }

        if (idleDelayMillis <= 0) {
            throw new IllegalArgumentException(
                    "Idle delay must be strictly positive");
        }

        if (failureDelayMillis <= 0) {
            throw new IllegalArgumentException(
                    "Failure delay must be strictly positive");
        }

        this.workerCount = workerCount;
        this.idleDelayMillis = idleDelayMillis;
        this.failureDelayMillis = failureDelayMillis;
    }

    private boolean alreadyStarted = false;

    public synchronized void start() {

        if (alreadyStarted) {
            return;
        }

        if (!threads.isEmpty()) { // patch for the case when stop() in the cleaning throws
            throw new IllegalStateException(
                    "Cannot start workers before previous cleanup completes");
        }

        logger.info("Starting {} workers", workerCount);

        try {
            for (int i = 0; i < workerCount; i++) {
                WorkerLoop workerLoop = new WorkerLoop(
                        jobWorker, idleDelayMillis, failureDelayMillis);

                Thread thread = new Thread(workerLoop, "barista-worker-" + i);

                threads.add(thread);
                thread.start();

                logger.debug("Started {}" , thread.getName());
            }

            alreadyStarted = true;

            logger.info("All workers started");

        } catch (RuntimeException | Error startupFailure) { // startup failure ,
            try {                                           // not all workers are started correctly
                boolean cleanupStatus = stop();
                if (!cleanupStatus) {
                    IllegalStateException p = new IllegalStateException(
                            "Worker cleanup timed out");
                    startupFailure.addSuppressed(p);
                }
            } catch (InterruptedException cleanupFailure) {
                Thread.currentThread().interrupt();
                startupFailure.addSuppressed(cleanupFailure);
            }

            throw startupFailure;
        }
    }

    public synchronized boolean stop() throws InterruptedException {

        logger.info("Stopping workers ...");

        alreadyStarted = false;

        long timeoutNanos = TimeUnit.SECONDS.toNanos(10);
        long startTime = System.nanoTime();

        for (Thread thread : threads) {
            thread.interrupt();
        }
        for (Thread thread : threads) {
            if (!thread.isAlive()) {
                continue;
            }
            long current = System.nanoTime();
            long elapsed = current - startTime;

            long remaining = timeoutNanos - elapsed;

            if (remaining <= 0) {
                logger.warn("Worker shutdown timed out");
                return false;
            }

            TimeUnit.NANOSECONDS.timedJoin(thread, remaining); // .join() expects ms

            if (thread.isAlive()) {
                logger.warn("Worker shutdown timed out - worker : {}" , thread.getName());
                return false;
            }

        }
        threads.clear();
        logger.info("All workers terminated");

        return true;
    }

    public synchronized boolean hasManagedWorkers() {
        return !threads.isEmpty();
    }
}
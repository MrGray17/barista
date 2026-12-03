package com.barista.config;

import com.barista.application.worker.WorkerLoop;
import com.barista.application.worker.WorkerManager;

import org.hibernate.validator.internal.util.logging.LoggerFactory;
import org.springframework.context.SmartLifecycle;

public class WorkerLifecycle implements SmartLifecycle {

    private final WorkerManager workerManager;

    public WorkerLifecycle(WorkerManager workerManager) {
        this.workerManager = workerManager;
    }

    @Override
    public void start() {
        workerManager.start();
    }
    
    @Override
    public boolean isRunning() {
        return workerManager.hasManagedWorkers();
    }

    @Override
    public void stop() {
        try {
            boolean stopped = workerManager.stop();

            if (!stopped) {
                throw new IllegalStateException(
                        "Worker shutdown timed out");
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();

            throw new IllegalStateException(
                    "Worker shutdown was interrupted", e);
        }
    }
}
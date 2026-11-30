package com.barista.config;

import org.springframework.context.annotation.Configuration;

import com.barista.application.job.DefaultFailureClassifier;
import com.barista.application.job.FailureClassifier;
import com.barista.application.job.GetJob;
import com.barista.application.job.HandleJobFailure;
import com.barista.application.job.JobRepository;
import com.barista.application.job.SubmitJob;
import com.barista.application.worker.ClaimJob;
import com.barista.application.worker.ExecuteJob;
import com.barista.application.worker.HandlerRegistry;
import com.barista.application.worker.JobHandler;
import com.barista.application.worker.handler.PrintMessageHandler;
import com.barista.job.RetryPolicy;
import java.util.List;

import java.time.Clock;
import java.time.Duration;

import org.springframework.context.annotation.Bean;

@Configuration
public class BaristaConfiguration {

    @Bean
    public FailureClassifier failureClassifier() {
        return new DefaultFailureClassifier();
    }

    @Bean
    public RetryPolicy retryPolicy() {
        return new RetryPolicy(Duration.ofSeconds(2),
                Duration.ofMinutes(1));
    }

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public HandleJobFailure handleJobFailure(
            FailureClassifier failureClassifier,
            RetryPolicy retryPolicy,
            Clock clock) {

        return new HandleJobFailure(
                failureClassifier,
                retryPolicy,
                clock);
    }

    @Bean
    public SubmitJob submitJob(JobRepository jobRepository, Clock clock) {
        return new SubmitJob(jobRepository, clock);
    }

    @Bean
    public GetJob getJob(JobRepository jobRepository) {
        return new GetJob(jobRepository);
    }

    @Bean
    public JobHandler printMessageHandler() {
        return new PrintMessageHandler();
    }

    @Bean
    public HandlerRegistry handlerRegistry(List<JobHandler> handlers) {
        return new HandlerRegistry(handlers);
    }

    @Bean
    public ExecuteJob executeJob(HandlerRegistry handlerRegistry,
            HandleJobFailure handleJobFailure , JobRepository jobRepository) {
        return new ExecuteJob(handlerRegistry, handleJobFailure , jobRepository);
    }

    @Bean 
    public ClaimJob claimJob (JobRepository jobRepository , Clock clock , HandlerRegistry handlerRegistry) {
        return new ClaimJob(jobRepository, clock , handlerRegistry) ;
    }
}
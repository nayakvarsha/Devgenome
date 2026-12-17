package com.devgenome.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * Bounded worker pool for repository analysis.
 *
 * A profile link can now queue up to 100 repositories. Each one clones a
 * repo and walks its history, so running them all at once would exhaust
 * disk, memory and network. Instead, {@code concurrency} repos run at a time
 * and the rest wait in the queue; the frontend's polling picks up each result
 * as it finishes.
 */
@Configuration
public class AsyncConfig implements AsyncConfigurer {

    @Value("${devgenome.analysis.concurrency:4}")
    private int concurrency;

    @Value("${devgenome.analysis.queue-capacity:500}")
    private int queueCapacity;

    @Override
    public Executor getAsyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(concurrency);
        executor.setMaxPoolSize(concurrency);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix("analysis-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.initialize();
        return executor;
    }
}

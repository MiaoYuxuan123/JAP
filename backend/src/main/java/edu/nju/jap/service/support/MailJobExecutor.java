package edu.nju.jap.service.support;

import edu.nju.jap.config.EmailRecoveryProperties;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class MailJobExecutor implements AutoCloseable {
    private static final Logger LOG = LoggerFactory.getLogger(MailJobExecutor.class);
    private final ThreadPoolExecutor executor;
    private final AtomicLong lastRejectionWarning = new AtomicLong(Long.MIN_VALUE);

    public MailJobExecutor(EmailRecoveryProperties properties) {
        AtomicInteger sequence = new AtomicInteger();
        executor = new ThreadPoolExecutor(properties.getWorkerThreads(), properties.getWorkerThreads(),
                0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(properties.getQueueCapacity()), job -> {
                    Thread worker = new Thread(job, "recovery-mail-" + sequence.incrementAndGet());
                    return worker;
                }, new ThreadPoolExecutor.AbortPolicy());
    }

    public boolean submit(Runnable job) {
        try {
            executor.execute(() -> {
                try {
                    job.run();
                } catch (RuntimeException ex) {
                    LOG.warn("Recovery mail job failed");
                }
            });
            return true;
        } catch (RejectedExecutionException ex) {
            long now = System.nanoTime();
            long previous = lastRejectionWarning.get();
            if ((previous == Long.MIN_VALUE || now - previous >= TimeUnit.MINUTES.toNanos(1))
                    && lastRejectionWarning.compareAndSet(previous, now)) {
                LOG.warn("Recovery mail queue rejected a job");
            }
            return false;
        }
    }

    @Override
    @PreDestroy
    public void close() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
                executor.awaitTermination(5, TimeUnit.SECONDS);
            }
        } catch (InterruptedException ex) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}

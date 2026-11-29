package edu.nju.jap.service.support;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Component
public class EmailRequestLimiter {
    private static final int MAX_SOURCES = 10_000;
    private static final int MAX_REQUESTS = 10;
    private final Clock clock;
    private final Map<String, Window> sources = new HashMap<>();
    private Instant nextCleanup = Instant.MIN;

    public EmailRequestLimiter(Clock clock) {
        this.clock = clock;
    }

    public synchronized boolean allow(String remoteAddr) {
        if (!StringUtils.hasText(remoteAddr)) return false;
        Instant now = clock.instant();
        if (!now.isBefore(nextCleanup)) {
            sources.values().removeIf(window -> !now.isBefore(window.expiresAt));
            nextCleanup = now.plusSeconds(1);
        }
        Window window = sources.get(remoteAddr);
        if (window != null && !now.isBefore(window.expiresAt)) {
            sources.remove(remoteAddr);
            window = null;
        }
        if (window == null) {
            if (sources.size() >= MAX_SOURCES) {
                sources.values().removeIf(entry -> !now.isBefore(entry.expiresAt));
                if (sources.size() >= MAX_SOURCES) return false;
            }
            window = new Window(now.plusSeconds(60));
            sources.put(remoteAddr, window);
        }
        if (window.count >= MAX_REQUESTS) return false;
        window.count++;
        return true;
    }

    private static class Window {
        final Instant expiresAt;
        int count;

        Window(Instant expiresAt) {
            this.expiresAt = expiresAt;
        }
    }
}

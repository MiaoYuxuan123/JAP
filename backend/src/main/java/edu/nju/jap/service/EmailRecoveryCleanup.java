package edu.nju.jap.service;

import edu.nju.jap.config.EmailRecoveryProperties;
import edu.nju.jap.mapper.EmailRecoveryTokenMapper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Component
public class EmailRecoveryCleanup {
    private final EmailRecoveryTokenMapper tokens;
    private final EmailRecoveryProperties properties;
    private final Clock clock;

    public EmailRecoveryCleanup(EmailRecoveryTokenMapper tokens, EmailRecoveryProperties properties, Clock clock) {
        this.tokens = tokens; this.properties = properties; this.clock = clock;
    }

    @Scheduled(fixedDelayString = "${jap.email-recovery.cleanup-delay-ms:3600000}", initialDelayString = "${jap.email-recovery.cleanup-delay-ms:3600000}")
    public void cleanup() {
        if (!properties.isEnabled()) return;
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        tokens.cleanup(now, now.minusHours(Math.max(1, properties.getCleanupHours())));
    }
}

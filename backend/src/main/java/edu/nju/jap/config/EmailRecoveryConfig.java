package edu.nju.jap.config;

import edu.nju.jap.service.support.MailConfigCrypto;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.mail.MailProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.nio.file.Path;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties({EmailRecoveryProperties.class, MailProperties.class})
public class EmailRecoveryConfig {
    @Bean
    public MailConfigCrypto mailConfigCrypto(@Value("${jap.mail-admin.key-file:./data/secure/mail-config.key}") String keyFile) {
        return new MailConfigCrypto(Path.of(keyFile));
    }

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    public Clock recoveryClock() {
        return Clock.systemUTC();
    }
}

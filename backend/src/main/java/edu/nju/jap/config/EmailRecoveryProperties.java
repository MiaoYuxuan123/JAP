package edu.nju.jap.config;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "jap.email-recovery")
public class EmailRecoveryProperties {
    private boolean enabled;
    private String publicBaseUrl;
    private String from;
    private String productName = "Judgment Annotation Platform";
    @Min(1) private int verifyMinutes = 30;
    @Min(1) private int resetMinutes = 15;
    @Min(1) private int cooldownSeconds = 60;
    @Min(1) private int maxPerHour = 5;
    @Min(1) private int queueCapacity = 100;
    @Min(1) private int workerThreads = 2;
    @Min(1) private int cleanupHours = 24;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getPublicBaseUrl() { return publicBaseUrl; }
    public void setPublicBaseUrl(String publicBaseUrl) { this.publicBaseUrl = publicBaseUrl; }
    public String getFrom() { return from; }
    public void setFrom(String from) { this.from = from; }
    public String getProductName() { return productName; }
    public void setProductName(String productName) { this.productName = productName; }
    public int getVerifyMinutes() { return verifyMinutes; }
    public void setVerifyMinutes(int verifyMinutes) { this.verifyMinutes = verifyMinutes; }
    public int getResetMinutes() { return resetMinutes; }
    public void setResetMinutes(int resetMinutes) { this.resetMinutes = resetMinutes; }
    public int getCooldownSeconds() { return cooldownSeconds; }
    public void setCooldownSeconds(int cooldownSeconds) { this.cooldownSeconds = cooldownSeconds; }
    public int getMaxPerHour() { return maxPerHour; }
    public void setMaxPerHour(int maxPerHour) { this.maxPerHour = maxPerHour; }
    public int getQueueCapacity() { return queueCapacity; }
    public void setQueueCapacity(int queueCapacity) { this.queueCapacity = queueCapacity; }
    public int getWorkerThreads() { return workerThreads; }
    public void setWorkerThreads(int workerThreads) { this.workerThreads = workerThreads; }
    public int getCleanupHours() { return cleanupHours; }
    public void setCleanupHours(int cleanupHours) { this.cleanupHours = cleanupHours; }
}

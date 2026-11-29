package edu.nju.jap.service.support;

/** One immutable sending snapshot. Never return this object from an HTTP endpoint. */
public record EffectiveMailSettings(String source, long revision, boolean enabled, String productName,
        String publicBaseUrl, String fromAddress, String smtpHost, Integer smtpPort,
        String smtpUsername, boolean smtpAuth, String securityMode, String password,
        boolean hasPassword, String problem) {
    public boolean available() { return enabled && problem == null; }
    @Override public String toString() {
        return "EffectiveMailSettings[source=" + source + ", revision=" + revision + ", redacted]";
    }
}

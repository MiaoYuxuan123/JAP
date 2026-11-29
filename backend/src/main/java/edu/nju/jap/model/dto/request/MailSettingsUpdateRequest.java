package edu.nju.jap.model.dto.request;

/** Password is write-only at the API boundary and must never appear in logs. */
public record MailSettingsUpdateRequest(Long revision, Boolean enabled, String productName,
        String publicBaseUrl, String fromAddress, String smtpHost, Integer smtpPort,
        String smtpUsername, Boolean smtpAuth, String securityMode, String password) {
    @Override public String toString() { return "MailSettingsUpdateRequest[redacted]"; }
}

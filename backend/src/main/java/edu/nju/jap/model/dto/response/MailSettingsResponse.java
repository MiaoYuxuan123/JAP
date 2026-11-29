package edu.nju.jap.model.dto.response;

import edu.nju.jap.service.support.EffectiveMailSettings;

public record MailSettingsResponse(String source, long revision, boolean enabled, String productName,
        String publicBaseUrl, String fromAddress, String smtpHost, Integer smtpPort,
        String smtpUsername, boolean smtpAuth, String securityMode, boolean hasPassword,
        boolean available, String problem) {
    public static MailSettingsResponse from(EffectiveMailSettings value) {
        return new MailSettingsResponse(value.source(), value.revision(), value.enabled(), value.productName(),
                value.publicBaseUrl(), value.fromAddress(), value.smtpHost(), value.smtpPort(),
                value.smtpUsername(), value.smtpAuth(), value.securityMode(), value.hasPassword(),
                value.available(), value.problem());
    }
}

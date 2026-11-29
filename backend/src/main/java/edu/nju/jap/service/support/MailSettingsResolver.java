package edu.nju.jap.service.support;

import edu.nju.jap.config.EmailRecoveryProperties;
import edu.nju.jap.mapper.MailServiceConfigMapper;
import edu.nju.jap.model.po.MailServiceConfig;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.mail.MailProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class MailSettingsResolver {
    public static final String DATABASE_PROBLEM = "邮件配置数据库不可用，请检查数据库连接及邮件配置表手动迁移";
    private final MailServiceConfigMapper mapper;
    private final MailConfigCrypto crypto;
    private final EmailRecoveryProperties recovery;
    private final MailProperties smtp;
    private final ObjectProvider<JavaMailSender> senders;

    public MailSettingsResolver(MailServiceConfigMapper mapper, MailConfigCrypto crypto,
            EmailRecoveryProperties recovery, MailProperties smtp, ObjectProvider<JavaMailSender> senders) {
        this.mapper = mapper; this.crypto = crypto; this.recovery = recovery; this.smtp = smtp; this.senders = senders;
    }

    /** Database failure is an unavailable database snapshot, never environmental fallback. */
    public EffectiveMailSettings resolve() {
        try {
            MailServiceConfig row = readStored();
            return row == null ? environment() : fromStored(row);
        } catch (ResponseStatusException ex) {
            return new EffectiveMailSettings("DATABASE", 0, false, null, null, null, null, null,
                    null, false, "NONE", null, false, DATABASE_PROBLEM);
        }
    }

    public MailServiceConfig readStored() {
        try { return mapper.select(); }
        catch (DataAccessException ex) { throw databaseError(); }
    }

    public EffectiveMailSettings environment() {
        boolean auth = Boolean.parseBoolean(smtp.getProperties().getOrDefault("mail.smtp.auth", "true"));
        boolean ssl = Boolean.parseBoolean(smtp.getProperties().getOrDefault("mail.smtp.ssl.enable", "false"));
        boolean starttls = Boolean.parseBoolean(smtp.getProperties().getOrDefault("mail.smtp.starttls.enable", "false"));
        String issue = ssl && starttls ? "SSL和STARTTLS不能同时启用" : null;
        if (issue == null) {
            try { if (senders.getIfAvailable() == null) issue = "环境变量邮件发送器不可用"; }
            catch (RuntimeException ex) { issue = "环境变量邮件发送器不可用"; }
        }
        EffectiveMailSettings value = new EffectiveMailSettings("ENVIRONMENT", 0, recovery.isEnabled(), recovery.getProductName(),
                recovery.getPublicBaseUrl(), recovery.getFrom(), smtp.getHost(), smtp.getPort(), smtp.getUsername(),
                auth, ssl ? "SSL" : starttls ? "STARTTLS" : "NONE", auth ? smtp.getPassword() : null,
                hasStoredPassword(smtp.getPassword()), issue);
        return withProblem(value, issue == null ? MailSettingsValidation.environmentProblem(value) : issue);
    }

    /** Save-only credential access after the caller verifies an unchanged host and account. */
    public String environmentPassword() { return smtp.getPassword(); }

    public static boolean hasStoredPassword(String value) { return value != null && !value.isEmpty(); }

    public EffectiveMailSettings fromStored(MailServiceConfig row) {
        return fromStored(row, false);
    }

    public EffectiveMailSettings fromStoredForTest(MailServiceConfig row) {
        return fromStored(row, true);
    }

    private EffectiveMailSettings fromStored(MailServiceConfig row, boolean transportOnly) {
        String password = null;
        String issue = null;
        boolean hasPassword = hasStoredPassword(row.getPasswordCiphertext());
        if (hasPassword) {
            try { password = crypto.decrypt(row.getPasswordCiphertext()); }
            catch (MailConfigCrypto.CryptoException ex) { issue = cryptoProblem(ex); }
        }
        boolean auth = Boolean.TRUE.equals(row.getSmtpAuth());
        EffectiveMailSettings value = new EffectiveMailSettings("DATABASE", row.getRevision(), Boolean.TRUE.equals(row.getEnabled()),
                row.getProductName(), row.getPublicBaseUrl(), row.getFromAddress(), row.getSmtpHost(), row.getSmtpPort(),
                row.getSmtpUsername(), auth, row.getSecurityMode(), auth ? password : null, hasPassword, issue);
        if (issue == null) issue = transportOnly ? MailSettingsValidation.transportProblem(value) : MailSettingsValidation.problem(value, true);
        return withProblem(value, issue);
    }

    private EffectiveMailSettings withProblem(EffectiveMailSettings value, String issue) {
        return new EffectiveMailSettings(value.source(), value.revision(), value.enabled(), value.productName(),
                value.publicBaseUrl(), value.fromAddress(), value.smtpHost(), value.smtpPort(), value.smtpUsername(),
                value.smtpAuth(), value.securityMode(), value.password(), value.hasPassword(), issue);
    }

    public static ResponseStatusException databaseError() {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, DATABASE_PROBLEM);
    }
    public static String cryptoProblem(MailConfigCrypto.CryptoException ex) {
        return switch (ex.getFailure()) {
            case KEY_MISSING -> "邮件密钥文件缺失，请恢复原密钥或明确输入新授权码保存";
            case KEY_INVALID, KEY_UNSAFE, KEY_UNAVAILABLE -> "邮件密钥文件损坏或无法安全访问，请运维修复后重试";
            case CIPHERTEXT_INVALID -> "已保存授权码无法解密，请恢复原密钥或重新输入授权码";
            case ENCRYPTION_FAILED -> "邮件授权码加密失败";
        };
    }
}

package edu.nju.jap.service.support;

import edu.nju.jap.config.EmailRecoveryProperties;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;
import jakarta.mail.MessagingException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

@Service
public class RecoveryMailService {
    private final EmailRecoveryProperties properties;
    private final ObjectProvider<JavaMailSender> senders;
    private final MailSettingsResolver resolver;
    private final SmtpSenderFactory factory;

    public RecoveryMailService(EmailRecoveryProperties properties, ObjectProvider<JavaMailSender> senders,
                               MailSettingsResolver resolver, SmtpSenderFactory factory) {
        this.properties = properties; this.senders = senders; this.resolver = resolver; this.factory = factory;
    }

    public boolean isAvailable() { return resolver.resolve().available(); }
    public boolean isEnabled() { return resolver.resolve().enabled(); }

    public void sendVerification(String email, String rawToken) {
        EffectiveMailSettings settings = availableSnapshot();
        String url = link(settings, "/verify-email", rawToken);
        send(settings, email, settings.productName() + " — 验证邮箱", settings.productName() + " 邮箱验证\n\n"
                + "请打开以下链接并确认验证邮箱，链接有效期为 " + properties.getVerifyMinutes() + " 分钟：\n"
                + url + "\n\n如果您没有申请验证，请忽略此邮件。",
                linkHtml(settings, "验证邮箱", url, properties.getVerifyMinutes()));
    }

    public void sendReset(String email, String rawToken) {
        EffectiveMailSettings settings = availableSnapshot();
        String url = link(settings, "/reset-password", rawToken);
        send(settings, email, settings.productName() + " — 重置密码", settings.productName() + " 密码重置\n\n"
                + "请打开以下链接设置新密码，链接有效期为 " + properties.getResetMinutes() + " 分钟：\n"
                + url + "\n\n如果您没有申请重置，请忽略此邮件。",
                linkHtml(settings, "重置密码", url, properties.getResetMinutes()));
    }

    public void sendPasswordChanged(String email) {
        EffectiveMailSettings settings = availableSnapshot();
        send(settings, email, settings.productName() + " — 密码已修改", settings.productName() + " 的账号密码已修改。\n\n"
                + "请使用新密码重新登录。如果不是您本人操作，请联系管理员。");
    }

    public void sendTest(EffectiveMailSettings settings, String recipient) {
        if (!"DATABASE".equals(settings.source()) || settings.problem() != null
                || MailSettingsValidation.transportProblem(settings) != null) {
            throw new IllegalStateException("Recovery email is unavailable");
        }
        send(settings, recipient, "邮件服务测试", "这是一封邮件服务配置测试邮件。\n\n收到此邮件表示当前保存的SMTP配置已成功提交邮件。");
    }

    private EffectiveMailSettings availableSnapshot() {
        EffectiveMailSettings settings = resolver.resolve();
        if (!settings.available()) throw new IllegalStateException("Recovery email is unavailable");
        return settings;
    }

    private String link(EffectiveMailSettings settings, String path, String rawToken) {
        return settings.publicBaseUrl().replaceAll("/+$", "") + path + "#token="
                + URLEncoder.encode(rawToken, StandardCharsets.UTF_8);
    }

    private void send(EffectiveMailSettings settings, String email, String subject, String text) {
        send(settings, email, subject, text, null);
    }

    private String linkHtml(EffectiveMailSettings settings, String action, String url, int minutes) {
        String href = HtmlUtils.htmlEscape(url, StandardCharsets.UTF_8.name());
        return "<!doctype html><html lang=\"zh-CN\"><head><meta charset=\"UTF-8\"></head><body>"
                + "<h2>" + HtmlUtils.htmlEscape(settings.productName(), StandardCharsets.UTF_8.name()) + "</h2>"
                + "<p>请点击下方按钮" + action + "，链接有效期为 " + minutes + " 分钟。</p>"
                + "<p><a href=\"" + href + "\" style=\"display:inline-block;padding:12px 24px;"
                + "background:#c91935;color:#fff;text-decoration:none;border-radius:4px\">" + action + "</a></p>"
                + "<p>也可打开以下完整链接：<br><a href=\"" + href + "\">" + href + "</a></p>"
                + "<p>如果您没有申请此操作，请忽略此邮件。</p></body></html>";
    }

    private void send(EffectiveMailSettings settings, String email, String subject, String text, String html) {
        try {
            JavaMailSender sender = "DATABASE".equals(settings.source()) ? factory.create(settings)
                    : factory.environment(senders.getObject(), settings);
            if (html == null) {
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(settings.fromAddress()); message.setTo(email); message.setSubject(subject); message.setText(text);
                sender.send(message);
            } else {
                var message = sender.createMimeMessage();
                var helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
                helper.setFrom(settings.fromAddress()); helper.setTo(email); helper.setSubject(subject);
                helper.setText(text, html);
                sender.send(message);
            }
        } catch (MessagingException | RuntimeException ex) {
            // SMTP exceptions can contain recipients, credentials and recovery tokens.
            throw new IllegalStateException("Recovery email delivery failed");
        }
    }
}

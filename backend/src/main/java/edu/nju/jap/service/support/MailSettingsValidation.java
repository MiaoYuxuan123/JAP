package edu.nju.jap.service.support;

import edu.nju.jap.model.dto.request.MailSettingsUpdateRequest;
import jakarta.mail.internet.InternetAddress;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.util.Arrays;
import java.util.Set;

/** Shared validation with fixed messages, never rejected values. */
public final class MailSettingsValidation {
    private MailSettingsValidation() { }

    public static void validateRequest(MailSettingsUpdateRequest value) {
        if (value == null || value.revision() == null || value.revision() < 0
                || value.enabled() == null || value.smtpAuth() == null) reject("邮件配置参数不完整");
        String issue = problem(value.productName(), value.publicBaseUrl(), value.fromAddress(), value.smtpHost(),
                value.smtpPort(), value.smtpUsername(), value.smtpAuth(), value.securityMode(), false, false);
        if (issue != null) reject(issue);
        if (!safe(value.password(), 2048)) reject("授权码格式或长度不正确");
    }

    public static String problem(EffectiveMailSettings value, boolean requireComplete) {
        return problem(value.productName(), value.publicBaseUrl(), value.fromAddress(), value.smtpHost(),
                value.smtpPort(), value.smtpUsername(), value.smtpAuth(), value.securityMode(),
                hasText(value.password()), requireComplete);
    }

    /** SMTP tests need no link or product name, but all supplied fields remain subject to format checks. */
    public static String transportProblem(EffectiveMailSettings value) {
        String issue = problem(value, false);
        if (issue != null) return issue;
        if (!hasText(value.fromAddress()) || !hasText(value.smtpHost()) || value.smtpPort() == null || value.securityMode() == null)
            return "SMTP配置尚未完整填写";
        if (value.smtpAuth() && (!hasText(value.smtpUsername()) || !hasText(value.password())))
            return "SMTP认证需要账号和授权码";
        return null;
    }

    /** The legacy environment sender can obtain credentials outside spring.mail properties. */
    public static String environmentProblem(EffectiveMailSettings value) {
        if (!hasText(value.smtpHost()) || !safeHeader(value.fromAddress()) || !safeHeader(value.productName())
                || !hasText(value.publicBaseUrl()) || !validPublicBaseUrl(value.publicBaseUrl()))
            return "环境变量邮件配置不可用";
        return null;
    }

    private static boolean safeHeader(String value) {
        return hasText(value) && !value.contains("\r") && !value.contains("\n");
    }

    private static String problem(String product, String url, String from, String host, Integer port,
            String username, boolean auth, String mode, boolean password, boolean complete) {
        if (!safe(product,128) || !safe(url,2048) || !safe(from,254) || !safe(host,255) || !safe(username,254))
            return "邮件配置字段格式或长度不正确";
        if (hasText(url) && !validPublicBaseUrl(url)) return "网站地址须为HTTP或HTTPS，且不能包含凭据、查询或路径遍历";
        if (hasText(from) && !validEmail(from)) return "发件邮箱格式不正确";
        if (hasText(host) && !validHost(host)) return "SMTP主机须为主机名或IP地址";
        if (port != null && (port < 1 || port > 65535)) return "SMTP端口须在1至65535之间";
        if (mode != null && !Set.of("SSL", "STARTTLS", "NONE").contains(mode)) return "邮件加密模式不正确";
        if (complete && (!hasText(product) || !hasText(url) || !hasText(from) || !hasText(host) || port == null || mode == null))
            return "邮件配置尚未完整填写";
        if (complete && auth && (!hasText(username) || !password)) return "SMTP认证需要账号和授权码";
        return null;
    }

    public static boolean hasText(String value) { return value != null && !value.isBlank(); }
    private static boolean safe(String value, int maximum) {
        return value == null || (value.length() <= maximum && value.chars().noneMatch(c -> c < 32 || c == 127));
    }
    private static boolean validEmail(String value) {
        try {
            InternetAddress address = new InternetAddress(value, true);
            address.validate();
            return address.getPersonal() == null && value.equals(address.getAddress()) && value.contains("@");
        } catch (Exception ex) { return false; }
    }
    private static boolean validHost(String value) {
        try {
            // URI parses the host without DNS lookups. Bare IPv6 is bracketed for parsing only.
            String candidate = value.contains(":") && !value.startsWith("[") ? "[" + value + "]" : value;
            URI uri = new URI("smtp://" + candidate);
            return uri.getHost() != null && uri.getRawUserInfo() == null && uri.getPort() == -1
                    && uri.getRawQuery() == null && uri.getRawFragment() == null && uri.getPath().isEmpty();
        } catch (Exception ex) { return false; }
    }
    private static boolean validPublicBaseUrl(String value) {
        try {
            URI uri = new URI(value);
            String path = uri.getPath();
            return uri.getHost() != null && uri.getRawUserInfo() == null && uri.getRawQuery() == null
                    && uri.getRawFragment() == null && (uri.getPort() == -1 || uri.getPort() >= 1 && uri.getPort() <= 65535)
                    && uri.normalize().equals(uri) && !path.contains("\\")
                    && Arrays.stream(path.split("/", -1)).noneMatch(segment -> segment.equals(".") || segment.equals(".."))
                    && ("https".equalsIgnoreCase(uri.getScheme())
                    || "http".equalsIgnoreCase(uri.getScheme()));
        } catch (Exception ex) { return false; }
    }
    public static void reject(String reason) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST, reason); }
}

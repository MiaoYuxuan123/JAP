package edu.nju.jap.service;

import edu.nju.jap.config.EmailRecoveryProperties;
import edu.nju.jap.mapper.EmailRecoveryTokenMapper;
import edu.nju.jap.mapper.SysUserMapper;
import edu.nju.jap.model.dto.request.*;
import edu.nju.jap.model.dto.response.EmailStatusResponse;
import edu.nju.jap.model.po.EmailRecoveryToken;
import edu.nju.jap.model.po.SysUser;
import edu.nju.jap.service.support.MailJobExecutor;
import edu.nju.jap.service.support.PasswordService;
import edu.nju.jap.service.support.RecoveryMailService;
import jakarta.validation.Validator;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Objects;

@Service
public class EmailRecoveryService {
    private static final String VERIFY = "VERIFY_EMAIL";
    private static final String RESET = "RESET_PASSWORD";
    private static final SecureRandom RANDOM = new SecureRandom();
    private final SysUserMapper users;
    private final EmailRecoveryTokenMapper tokens;
    private final PasswordService passwords;
    private final RecoveryMailService mail;
    private final MailJobExecutor jobs;
    private final EmailRecoveryProperties properties;
    private final Clock clock;
    private final Validator validator;

    public EmailRecoveryService(SysUserMapper users, EmailRecoveryTokenMapper tokens, PasswordService passwords,
                                RecoveryMailService mail, MailJobExecutor jobs, EmailRecoveryProperties properties,
                                Clock clock, Validator validator) {
        this.users = users; this.tokens = tokens; this.passwords = passwords; this.mail = mail;
        this.jobs = jobs; this.properties = properties; this.clock = clock; this.validator = validator;
    }

    public EmailStatusResponse status(long userId) {
        SysUser user = requireUser(users.selectById(userId));
        EmailRecoveryToken pending = mail.isEnabled() ? tokens.selectPendingVerification(userId, now()) : null;
        if (pending != null && !Objects.equals(pending.getCredentialVersion(), user.getCredentialVersion())) pending = null;
        return new EmailStatusResponse(user.getEmail(), pending == null ? null : pending.getEmail(),
                pending == null ? null : pending.getExpiresAt(), mail.isAvailable());
    }

    @Transactional
    public void sendVerification(long userId, String email, String currentPassword) {
        BindEmailRequest request = new BindEmailRequest(email, currentPassword);
        validate(request);
        requireAvailable();
        SysUser user = requireUser(users.selectByIdForUpdate(userId));
        if (!passwords.matches(currentPassword, user.getPasswordHash())) {
            throw error(HttpStatus.BAD_REQUEST, "当前密码不正确");
        }
        issue(user, VERIFY, request.email());
    }

    @Transactional
    public void verifyEmail(String rawToken) {
        validate(new EmailTokenRequest(rawToken));
        requireEnabled();
        LockedToken locked = lockToken(rawToken, VERIFY);
        try {
            users.updateEmail(locked.user().getId(), locked.token().getEmail());
        } catch (DuplicateKeyException ex) {
            throw error(HttpStatus.CONFLICT, "该邮箱已绑定其他账号");
        }
        LocalDateTime now = now();
        consume(locked.token(), now);
        tokens.invalidatePurpose(locked.user().getId(), VERIFY, now);
        tokens.invalidatePurpose(locked.user().getId(), RESET, now);
    }

    // The initial email lookup must not pin an RR snapshot before waiting for the account lock.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void sendResetLink(String email) {
        ForgotPasswordRequest request = new ForgotPasswordRequest(email);
        validate(request);
        if (!mail.isAvailable()) return;
        SysUser found = users.selectByEmail(request.email());
        if (!active(found)) return;
        SysUser user = users.selectByIdForUpdate(found.getId());
        // The email may have changed while waiting for the account lock.
        if (!active(user) || !Objects.equals(user.getEmail(), request.email())) return;
        issue(user, RESET, request.email());
    }

    @Transactional
    public void resetPassword(String rawToken, String newPassword) {
        validate(new ResetPasswordRequest(rawToken, newPassword));
        requireEnabled();
        LockedToken locked = lockToken(rawToken, RESET);
        LocalDateTime now = now();
        consume(locked.token(), now);
        users.updatePassword(locked.user().getId(), passwords.hash(newPassword));
        tokens.invalidateAll(locked.user().getId(), now);
        String email = locked.user().getEmail();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() {
                // Neither queue rejection nor notification failure can undo a committed password change.
                try { jobs.submit(() -> mail.sendPasswordChanged(email)); } catch (RuntimeException ignored) { }
            }
        });
    }

    private LockedToken lockToken(String rawToken, String purpose) {
        String hash = digest(rawToken);
        EmailRecoveryToken located = tokens.selectByHash(hash);
        if (located == null) throw invalidToken();
        // All credential writers use this lock order: account first, token second.
        SysUser user = users.selectByIdForUpdate(located.getUserId());
        EmailRecoveryToken token = tokens.selectByHashForUpdate(hash);
        if (!active(user) || token == null || !Objects.equals(token.getUserId(), user.getId())
                || !purpose.equals(token.getPurpose()) || token.getConsumedAt() != null
                || !token.getExpiresAt().isAfter(now())
                || !Objects.equals(token.getCredentialVersion(), user.getCredentialVersion())
                || (RESET.equals(purpose) && !Objects.equals(token.getEmail(), user.getEmail()))) {
            throw invalidToken();
        }
        return new LockedToken(user, token);
    }

    private void issue(SysUser user, String purpose, String email) {
        LocalDateTime now = now();
        LocalDateTime latest = tokens.latestCreatedAt(user.getId(), purpose);
        if ((latest != null && latest.plusSeconds(properties.getCooldownSeconds()).isAfter(now))
                || tokens.countRecent(user.getId(), purpose, now.minusHours(1)) >= properties.getMaxPerHour()) {
            throw error(HttpStatus.TOO_MANY_REQUESTS, "邮件请求过于频繁，请稍后重试");
        }
        byte[] bytes = new byte[32]; RANDOM.nextBytes(bytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        EmailRecoveryToken token = new EmailRecoveryToken();
        token.setUserId(user.getId()); token.setPurpose(purpose); token.setEmail(email);
        token.setTokenHash(digest(rawToken)); token.setCredentialVersion(user.getCredentialVersion());
        token.setCreatedAt(now);
        token.setExpiresAt(now.plusMinutes(VERIFY.equals(purpose) ? properties.getVerifyMinutes() : properties.getResetMinutes()));
        tokens.invalidatePurpose(user.getId(), purpose, now);
        tokens.insert(token);
        try {
            if (VERIFY.equals(purpose)) mail.sendVerification(email, rawToken); else mail.sendReset(email, rawToken);
        } catch (RuntimeException ex) {
            throw error(HttpStatus.SERVICE_UNAVAILABLE, "邮件发送失败，请稍后重试");
        }
    }

    private void consume(EmailRecoveryToken token, LocalDateTime now) {
        if (tokens.consume(token.getId(), now) != 1) throw invalidToken();
    }
    private void validate(Object request) {
        if (!validator.validate(request).isEmpty()) throw error(HttpStatus.BAD_REQUEST, "参数错误");
    }
    private void requireAvailable() {
        if (!mail.isAvailable()) throw error(HttpStatus.SERVICE_UNAVAILABLE, "邮件服务暂不可用");
    }
    private void requireEnabled() {
        if (!mail.isEnabled()) throw error(HttpStatus.SERVICE_UNAVAILABLE, "邮件服务暂不可用");
    }
    private SysUser requireUser(SysUser user) {
        if (!active(user)) throw error(HttpStatus.NOT_FOUND, "用户不存在");
        return user;
    }
    private boolean active(SysUser user) { return user != null && !Integer.valueOf(1).equals(user.getIsDeleted()); }
    private LocalDateTime now() { return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC); }
    private ResponseStatusException invalidToken() { return error(HttpStatus.BAD_REQUEST, "链接无效或已过期，请重新申请"); }
    private ResponseStatusException error(HttpStatus status, String message) { return new ResponseStatusException(status, message); }
    private static String digest(String rawToken) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.US_ASCII))); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException("SHA-256 is unavailable"); }
    }
    private record LockedToken(SysUser user, EmailRecoveryToken token) {}
}

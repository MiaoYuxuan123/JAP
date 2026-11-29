package edu.nju.jap.service;

import edu.nju.jap.mapper.MailServiceConfigMapper;
import edu.nju.jap.mapper.SysUserMapper;
import edu.nju.jap.model.dto.request.MailSettingsUpdateRequest;
import edu.nju.jap.model.dto.response.MailSettingsResponse;
import edu.nju.jap.model.entity.User;
import edu.nju.jap.model.po.MailServiceConfig;
import edu.nju.jap.model.po.SysUser;
import edu.nju.jap.service.support.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Objects;

@Service
public class AdminMailSettingsService {
    private final SysUserMapper users;
    private final MailServiceConfigMapper mapper;
    private final MailSettingsResolver resolver;
    private final MailConfigCrypto crypto;
    private final TransactionTemplate transaction;
    private final Clock clock;

    public AdminMailSettingsService(SysUserMapper users, MailServiceConfigMapper mapper, MailSettingsResolver resolver,
            MailConfigCrypto crypto, PlatformTransactionManager transactions, Clock clock) {
        this.users = users; this.mapper = mapper; this.resolver = resolver; this.crypto = crypto;
        this.transaction = new TransactionTemplate(transactions); this.clock = clock;
    }

    public MailSettingsResponse get(HttpServletRequest request) {
        requireAdmin(request, false);
        EffectiveMailSettings value = resolver.resolve();
        if (MailSettingsResolver.DATABASE_PROBLEM.equals(value.problem())) throw MailSettingsResolver.databaseError();
        return MailSettingsResponse.from(value);
    }

    public MailSettingsResponse save(MailSettingsUpdateRequest input, HttpServletRequest request) {
        try {
            // Catch database failures outside execute, including transaction begin/commit failures.
            return transaction.execute(status -> {
                SysUser admin = requireAdmin(request, true);
                MailSettingsValidation.validateRequest(input);
                MailServiceConfig current = resolver.readStored();
                long revision = current == null ? 0 : current.getRevision();
                if (input.revision() != revision) throw conflict();
                MailServiceConfig row = toRow(input);
                row.setPasswordCiphertext(passwordCiphertext(input, current));
                EffectiveMailSettings candidate = resolver.fromStored(withRevision(row, revision));
                if (candidate.problem() != null && input.enabled()) MailSettingsValidation.reject(candidate.problem());
                row.setUpdatedBy(admin.getId());
                row.setUpdatedAt(LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
                if (current == null) {
                    try { mapper.insert(row); }
                    catch (DuplicateKeyException ex) { throw conflict(); }
                } else if (mapper.update(row, revision) != 1) throw conflict();
                // The mapper deliberately does not mutate the PO revision.
                return MailSettingsResponse.from(resolver.fromStored(resolver.readStored()));
            });
        } catch (MailConfigCrypto.CryptoException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, MailSettingsResolver.cryptoProblem(ex));
        } catch (DataAccessException | TransactionException ex) { throw MailSettingsResolver.databaseError(); }
    }

    public EffectiveMailSettings loadForTest(long expectedRevision, HttpServletRequest request) {
        requireAdmin(request, false);
        MailServiceConfig row = resolver.readStored();
        if (row == null || row.getRevision() != expectedRevision) throw conflict();
        EffectiveMailSettings value = resolver.fromStoredForTest(row);
        if (value.problem() != null) MailSettingsValidation.reject(value.problem());
        return value; // A complete disabled configuration is intentionally testable.
    }

    private SysUser requireAdmin(HttpServletRequest request, boolean lock) {
        if (!(request.getAttribute("currentUser") instanceof User principal)) throw unauthorized();
        try {
            SysUser current = lock ? users.selectByIdForUpdate(principal.id) : users.selectById(principal.id);
            if (current == null || Integer.valueOf(1).equals(current.getIsDeleted())
                    || principal.credentialVersion != (current.getCredentialVersion() == null ? 0 : current.getCredentialVersion()))
                throw unauthorized();
            if (!"admin".equalsIgnoreCase(current.getRole())) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅超级管理员可管理邮件服务");
            return current;
        } catch (DataAccessException ex) { throw MailSettingsResolver.databaseError(); }
    }

    private String passwordCiphertext(MailSettingsUpdateRequest input, MailServiceConfig current) {
        if (MailSettingsValidation.hasText(input.password())) return crypto.encrypt(input.password());
        if (current != null) {
            String ciphertext = current.getPasswordCiphertext();
            // Blank saves must surface unreadable credentials even when disabling SMTP authentication.
            if (MailSettingsResolver.hasStoredPassword(ciphertext)) crypto.decrypt(ciphertext);
            if (sameIdentity(input, current.getSmtpHost(), current.getSmtpUsername())) return ciphertext;
            if (input.smtpAuth()) MailSettingsValidation.reject("修改SMTP主机或账号后请重新输入授权码");
            return null;
        }
        EffectiveMailSettings environment = resolver.environment();
        if (sameIdentity(input, environment.smtpHost(), environment.smtpUsername())) {
            if (MailSettingsValidation.hasText(resolver.environmentPassword())) return crypto.encrypt(resolver.environmentPassword());
        } else if (input.smtpAuth() && environment.hasPassword()) MailSettingsValidation.reject("修改SMTP主机或账号后请重新输入授权码");
        return null;
    }

    private boolean sameIdentity(MailSettingsUpdateRequest input, String host, String username) {
        return Objects.equals(input.smtpHost(), host) && Objects.equals(input.smtpUsername(), username);
    }
    private MailServiceConfig withRevision(MailServiceConfig row, long revision) { row.setRevision(revision); return row; }
    private MailServiceConfig toRow(MailSettingsUpdateRequest value) {
        MailServiceConfig row = new MailServiceConfig();
        row.setEnabled(value.enabled()); row.setProductName(value.productName()); row.setPublicBaseUrl(value.publicBaseUrl());
        row.setFromAddress(value.fromAddress()); row.setSmtpHost(value.smtpHost()); row.setSmtpPort(value.smtpPort());
        row.setSmtpUsername(value.smtpUsername()); row.setSmtpAuth(value.smtpAuth()); row.setSecurityMode(value.securityMode());
        return row;
    }
    private ResponseStatusException conflict() { return new ResponseStatusException(HttpStatus.CONFLICT, "邮件配置已变化，请重新加载后重试"); }
    private ResponseStatusException unauthorized() { return new ResponseStatusException(HttpStatus.UNAUTHORIZED, "登录已失效，请重新登录"); }
}

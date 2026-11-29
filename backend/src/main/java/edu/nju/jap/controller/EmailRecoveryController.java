package edu.nju.jap.controller;

import edu.nju.jap.common.ApiResponse;
import edu.nju.jap.model.dto.request.*;
import edu.nju.jap.model.dto.response.EmailStatusResponse;
import edu.nju.jap.service.EmailRecoveryService;
import edu.nju.jap.service.support.CurrentUserService;
import edu.nju.jap.service.support.EmailRequestLimiter;
import edu.nju.jap.service.support.MailJobExecutor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
public class EmailRecoveryController {
    private final EmailRecoveryService recovery;
    private final CurrentUserService currentUsers;
    private final EmailRequestLimiter limiter;
    private final MailJobExecutor jobs;

    public EmailRecoveryController(EmailRecoveryService recovery, CurrentUserService currentUsers,
                                   EmailRequestLimiter limiter, MailJobExecutor jobs) {
        this.recovery = recovery; this.currentUsers = currentUsers; this.limiter = limiter; this.jobs = jobs;
    }

    @GetMapping("/users/me/email")
    ApiResponse<EmailStatusResponse> status(HttpServletRequest request) {
        return ApiResponse.ok(recovery.status(currentUsers.requireCurrent(request).id));
    }

    @PostMapping("/users/me/email/verification")
    ApiResponse<Void> sendVerification(@Valid @RequestBody BindEmailRequest body, HttpServletRequest request) {
        allowSource(request);
        recovery.sendVerification(currentUsers.requireCurrent(request).id, body.email(), body.currentPassword());
        return ApiResponse.ok("验证邮件已发送，请检查收件箱及垃圾邮件", null);
    }

    @PostMapping("/auth/email/verify")
    ApiResponse<Void> verify(@Valid @RequestBody EmailTokenRequest body) {
        recovery.verifyEmail(body.token());
        return ApiResponse.ok("邮箱验证成功", null);
    }

    @PostMapping("/auth/password/forgot")
    ApiResponse<Void> forgot(@Valid @RequestBody ForgotPasswordRequest body, HttpServletRequest request) {
        allowSource(request);
        // Account lookup and SMTP run only inside the bounded worker queue.
        jobs.submit(() -> recovery.sendResetLink(body.email()));
        return ApiResponse.ok("如果该邮箱已绑定账号，我们会发送密码重置邮件，请检查收件箱及垃圾邮件。", null);
    }

    @PostMapping("/auth/password/reset")
    ApiResponse<Void> reset(@Valid @RequestBody ResetPasswordRequest body) {
        recovery.resetPassword(body.token(), body.newPassword());
        return ApiResponse.ok("密码重置成功，请使用新密码登录", null);
    }

    private void allowSource(HttpServletRequest request) {
        if (!limiter.allow(request.getRemoteAddr())) throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁，请稍后重试");
    }
}

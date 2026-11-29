package edu.nju.jap.controller;

import edu.nju.jap.common.ApiResponse;
import edu.nju.jap.model.dto.request.MailSettingsUpdateRequest;
import edu.nju.jap.model.dto.request.MailSettingsTestRequest;
import edu.nju.jap.model.dto.response.MailSettingsResponse;
import edu.nju.jap.service.AdminMailSettingsService;
import edu.nju.jap.service.support.EmailRequestLimiter;
import edu.nju.jap.service.support.RecoveryMailService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/mail-settings")
public class AdminMailSettingsController {
    private final AdminMailSettingsService service;
    private final RecoveryMailService mail;
    private final EmailRequestLimiter limiter;
    public AdminMailSettingsController(AdminMailSettingsService service, RecoveryMailService mail, EmailRequestLimiter limiter) {
        this.service = service; this.mail = mail; this.limiter = limiter;
    }
    @GetMapping public ApiResponse<MailSettingsResponse> get(HttpServletRequest request) {
        return ApiResponse.ok(service.get(request));
    }
    @PutMapping public ApiResponse<MailSettingsResponse> save(@RequestBody MailSettingsUpdateRequest value, HttpServletRequest request) {
        return ApiResponse.ok(service.save(value, request));
    }
    @PostMapping("/test") public ApiResponse<Void> test(@Valid @RequestBody MailSettingsTestRequest value, HttpServletRequest request) {
        var settings = service.loadForTest(value.revision(), request);
        if (!limiter.allow(request.getRemoteAddr()))
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "请求过于频繁，请稍后重试");
        try { mail.sendTest(settings, value.email()); }
        catch (RuntimeException ex) { throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "测试邮件发送失败，请检查配置后重试"); }
        return ApiResponse.ok("测试邮件已提交SMTP，请检查收件箱及垃圾邮件", null);
    }
}

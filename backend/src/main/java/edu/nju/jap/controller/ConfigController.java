package edu.nju.jap.controller;

import edu.nju.jap.common.ApiResponse;
import edu.nju.jap.model.entity.GuideConfig;
import edu.nju.jap.service.ConfigService;
import edu.nju.jap.model.entity.User;
import edu.nju.jap.service.support.GuideAttachment;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/configs/versions")
public class ConfigController {
    private final ConfigService configService;

    public ConfigController(ConfigService configService) {
        this.configService = configService;
    }

    @GetMapping
    ApiResponse<List<GuideConfig>> list() {
        return ApiResponse.ok(configService.list());
    }

    @GetMapping("/{id}")
    ApiResponse<GuideConfig> get(@PathVariable long id) {
        return ApiResponse.ok(configService.requireConfig(id));
    }

    @GetMapping("/active")
    ApiResponse<GuideConfig> active() {
        return ApiResponse.ok(configService.active());
    }

    @PostMapping
    ApiResponse<Map<String, Object>> create(@RequestAttribute("currentUser") User user, @RequestBody Map<String, Object> body) {
        requireAdmin(user);
        long id = configService.create(body);
        return ApiResponse.ok("配置保存成功", Map.of("configId", id));
    }

    @PutMapping("/{id}")
    ApiResponse<GuideConfig> update(@RequestAttribute("currentUser") User user, @PathVariable long id, @RequestBody Map<String, Object> body) {
        requireAdmin(user);
        return ApiResponse.ok("配置更新成功", configService.update(id, body));
    }

    @DeleteMapping("/{id}")
    ApiResponse<Void> delete(@RequestAttribute("currentUser") User user, @PathVariable long id) {
        requireAdmin(user);
        configService.delete(id);
        return ApiResponse.ok("删除成功", null);
    }

    @PostMapping("/{id}/attachment")
    ApiResponse<Void> uploadAttachment(@RequestAttribute("currentUser") User user, @PathVariable int id, @RequestParam("file") MultipartFile file) throws IOException {
        requireAdmin(user);
        configService.uploadAttachment(id, file);
        return ApiResponse.ok("附件上传成功", null);
    }

    @GetMapping("/{id}/attachment")
    ResponseEntity<?> downloadAttachment(@PathVariable int id, @RequestAttribute("currentUser") User user) {
        if (!user.canCreateTask) requireAdmin(user);
        var config = configService.requireConfig(id);
        return new GuideAttachment(configService.getAttachmentFile(id).toPath(), config.attachmentName).response();
    }

    private void requireAdmin(User user) {
        if (!"admin".equals(user.role)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "需要管理员权限");
    }
}

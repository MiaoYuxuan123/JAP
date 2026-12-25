package edu.nju.jap.controller;

import edu.nju.jap.common.ApiResponse;
import edu.nju.jap.model.dto.response.TaskDetail;
import edu.nju.jap.model.entity.ArbitrationResult;
import edu.nju.jap.service.TaskService;
import edu.nju.jap.service.ConfigService;
import edu.nju.jap.service.support.GuideAttachment;
import org.springframework.http.ResponseEntity;
import edu.nju.jap.service.TaskDocumentUploadService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/tasks")
public class TaskController {
    private final TaskService taskService;
    private final TaskDocumentUploadService taskDocumentUploadService;

    private final ConfigService configs;

    public TaskController(TaskService taskService, TaskDocumentUploadService taskDocumentUploadService, ConfigService configs) {
        this.configs = configs;
        this.taskService = taskService;
        this.taskDocumentUploadService = taskDocumentUploadService;
    }

    @GetMapping
    ApiResponse<Map<String, Object>> list(@RequestParam(required = false) String status,
                                          @RequestParam(required = false) String keyword,
                                          @RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "10") int pageSize,
                                          @RequestParam(defaultValue = "createdDesc") String sort,
                                          HttpServletRequest request) {
        return ApiResponse.ok(taskService.list(status, keyword, page, pageSize, sort, request));
    }

    @GetMapping("/home-summary")
    ApiResponse<Map<String, Object>> homeSummary(HttpServletRequest request) {
        return ApiResponse.ok(Map.of("items", taskService.homeSummary(request)));
    }

    @GetMapping("/my")
    ApiResponse<Map<String, Object>> myTasks(@RequestParam(required = false) String keyword,
                                              @RequestParam(defaultValue = "1") int page,
                                              @RequestParam(defaultValue = "10") int pageSize,
                                              @RequestParam(defaultValue = "createdDesc") String sort,
                                              HttpServletRequest request) {
        return ApiResponse.ok(taskService.myTasks(keyword, page, pageSize, sort, request));
    }

    @PostMapping
    ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        long id = taskService.create(body, request);
        return ApiResponse.ok("任务创建成功", Map.of("taskId", id));
    }

    @PostMapping("/documents/upload")
    ApiResponse<Map<String, Object>> uploadDocuments(@RequestParam("files") MultipartFile[] files) {
        return ApiResponse.ok("解析完成", taskDocumentUploadService.upload(files));
    }

    @GetMapping("/{id}/guide")
    ApiResponse<?> guide(@PathVariable int id, HttpServletRequest request) {
        return ApiResponse.ok(Map.of("config", taskService.guide(id, request)));
    }

    @GetMapping("/{id}/guide/attachment")
    ResponseEntity<?> guideAttachment(@PathVariable int id, HttpServletRequest request) {
        var guide = taskService.guide(id, request);
        return new GuideAttachment(configs.getAttachmentFile((int) guide.id).toPath(), guide.attachmentName).response();
    }

    @GetMapping("/{id}")
    ApiResponse<TaskDetail> detail(@PathVariable long id) {
        return ApiResponse.ok(taskService.detail(id));
    }

    @PutMapping("/{id}/stage")
    ApiResponse<TaskDetail> advance(@PathVariable long id, @RequestBody Map<String, Object> body) {
        return ApiResponse.ok("阶段已推进", taskService.advance(id, body));
    }

    @PutMapping("/{id}/config")
    ApiResponse<TaskDetail> updateConfig(@PathVariable long id, @RequestBody Map<String, Object> body,
                                         HttpServletRequest request) {
        return ApiResponse.ok("配置已更新", taskService.updateConfig(id, body, request));
    }

    @DeleteMapping("/{id}")
    ApiResponse<Void> delete(@PathVariable long id, HttpServletRequest request) {
        taskService.delete(id, request);
        return ApiResponse.ok("任务已删除", null);
    }

    @GetMapping("/{taskId}/items")
    ApiResponse<List<Map<String, Object>>> items(@PathVariable long taskId) {
        return ApiResponse.ok(taskService.items(taskId));
    }

    @GetMapping("/{taskId}/items/{dataId}")
    ApiResponse<Map<String, Object>> item(@PathVariable long taskId, @PathVariable long dataId,
                                          @RequestParam(required = false) Long sourceUserId,
                                          @RequestParam(required = false) Boolean sourceArbitration,
                                          HttpServletRequest request) {
        return ApiResponse.ok(taskService.item(taskId, dataId, sourceUserId, sourceArbitration, request));
    }

    @GetMapping("/{taskId}/results")
    ApiResponse<List<ArbitrationResult>> results(@PathVariable long taskId) {
        return ApiResponse.ok(taskService.results(taskId));
    }

    @GetMapping("/{taskId}/export")
    void export(@PathVariable long taskId) {
        taskService.export(taskId);
    }
}

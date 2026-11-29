package edu.nju.jap.controller;

import edu.nju.jap.common.ApiResponse;
import edu.nju.jap.model.dto.request.SegmentationSubmit;
import edu.nju.jap.service.SegmentationService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/segmentations")
public class SegmentationController {
    private final SegmentationService service;

    public SegmentationController(SegmentationService service) { this.service = service; }

    @PostMapping("/submit")
    ApiResponse<Void> submit(@RequestBody SegmentationSubmit body, HttpServletRequest request) {
        service.submit(body, request);
        return ApiResponse.ok(body.isDraft() ? "文本切割草稿已保存" : "文本切割已提交", null);
    }

    @GetMapping("/tasks/{taskId}/items/{dataId}")
    ApiResponse<Map<String, Object>> item(@PathVariable long taskId, @PathVariable long dataId,
                                          HttpServletRequest request) {
        return ApiResponse.ok(service.item(taskId, dataId, request));
    }
}

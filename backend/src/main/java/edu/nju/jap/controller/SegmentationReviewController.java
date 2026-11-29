package edu.nju.jap.controller;

import edu.nju.jap.common.ApiResponse;
import edu.nju.jap.model.dto.request.SegmentationSubmit;
import edu.nju.jap.service.SegmentationReviewService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/segmentation-reviews")
public class SegmentationReviewController {
    private final SegmentationReviewService service;

    public SegmentationReviewController(SegmentationReviewService service) { this.service = service; }

    @GetMapping("/{taskId}")
    ApiResponse<Map<String, Object>> review(@PathVariable long taskId, HttpServletRequest request) {
        return ApiResponse.ok(service.review(taskId, request));
    }

    @PostMapping("/adopt")
    ApiResponse<Void> adopt(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        service.adopt(body, request);
        return ApiResponse.ok("文本切割裁定已确认", null);
    }

    @PostMapping("/manual")
    ApiResponse<Void> manual(@RequestBody SegmentationSubmit body, HttpServletRequest request) {
        service.manual(body, request);
        return ApiResponse.ok("文本切割裁定草稿已保存", null);
    }

    @PostMapping("/confirm")
    ApiResponse<Void> confirm(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        service.confirm(body, request);
        return ApiResponse.ok("文本切割裁定已确认", null);
    }

    @PostMapping("/cancel-pending")
    ApiResponse<Void> cancelPending(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        service.cancelPending(body, request);
        return ApiResponse.ok("已取消待确认的文本切割裁定结果", null);
    }

    @PostMapping("/revoke")
    ApiResponse<Void> revoke(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        service.revoke(body, request);
        return ApiResponse.ok("已撤销文本切割裁定", null);
    }

    @PostMapping("/reject")
    ApiResponse<Void> reject(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        service.reject(body, request);
        return ApiResponse.ok("文本切割已退回", null);
    }
}

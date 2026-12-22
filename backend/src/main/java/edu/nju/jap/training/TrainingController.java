package edu.nju.jap.training;

import edu.nju.jap.common.ApiResponse;
import edu.nju.jap.model.entity.User;
import edu.nju.jap.service.support.CurrentUserService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/training")
public class TrainingController {

    private final TrainingService trainingService;
    private final CurrentUserService currentUserService;

    public TrainingController(TrainingService trainingService, CurrentUserService currentUserService) {
        this.trainingService = trainingService;
        this.currentUserService = currentUserService;
    }

    @GetMapping("/dashboard")
    public ApiResponse<Map<String, Object>> dashboard(HttpServletRequest request) {
        User user = currentUserService.requireCurrent(request);
        return ApiResponse.ok(trainingService.getDashboard(user));
    }

    @GetMapping("/literacy/events")
    public ApiResponse<Map<String, Object>> literacyEvents(
            @RequestParam(defaultValue = "60") int limit,
            @RequestParam(required = false) String cursor,
            HttpServletRequest request
    ) {
        User user = currentUserService.requireCurrent(request);
        return ApiResponse.ok(trainingService.getLiteracyEvents(user, limit, cursor));
    }

    @GetMapping("/cases")
    public ApiResponse<List<Map<String, Object>>> cases(HttpServletRequest request) {
        User user = currentUserService.requireCurrent(request);
        return ApiResponse.ok(trainingService.listCases(user.id));
    }

    @GetMapping("/cases/{caseCode}")
    public ApiResponse<Map<String, Object>> caseDetail(
            @PathVariable String caseCode,
            @RequestParam(defaultValue = "XRAY") String mode,
            HttpServletRequest request
    ) {
        User user = currentUserService.requireCurrent(request);
        return ApiResponse.ok(trainingService.getCaseDetail(user.id, caseCode, mode));
    }

    @GetMapping("/exemplars")
    public ApiResponse<List<Map<String, Object>>> exemplars() {
        return ApiResponse.ok(trainingService.getExemplars());
    }

    @PostMapping("/tasks")
    public ApiResponse<Map<String, Object>> createTask(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request
    ) {
        User user = currentUserService.requireCurrent(request);
        return ApiResponse.ok(trainingService.createTrainingTask(user, body));
    }

    @PostMapping("/attempts")
    public ApiResponse<Map<String, Object>> submitAttempt(
            @RequestBody Map<String, Object> body,
            HttpServletRequest request
    ) {
        User user = currentUserService.requireCurrent(request);
        return ApiResponse.ok(trainingService.submitAttempt(user, body));
    }

    @GetMapping("/attempts/{attemptId}")
    public ApiResponse<Map<String, Object>> attemptDetail(
            @PathVariable long attemptId,
            HttpServletRequest request
    ) {
        User user = currentUserService.requireCurrent(request);
        return ApiResponse.ok(trainingService.getAttemptDetail(user, attemptId));
    }

    @PostMapping("/attempts/{attemptId}/comment")
    public ApiResponse<Map<String, Object>> commentAttempt(
            @PathVariable long attemptId,
            @RequestBody Map<String, Object> body,
            HttpServletRequest request
    ) {
        User user = currentUserService.requireCurrent(request);
        String comment = String.valueOf(body.getOrDefault("comment", ""));
        trainingService.saveTeacherComment(attemptId, comment);
        return ApiResponse.ok(trainingService.getAttemptDetail(user, attemptId));
    }
}

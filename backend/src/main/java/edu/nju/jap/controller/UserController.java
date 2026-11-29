package edu.nju.jap.controller;

import edu.nju.jap.common.ApiResponse;
import edu.nju.jap.model.dto.response.LoginResponse;
import edu.nju.jap.model.dto.response.UserVO;
import edu.nju.jap.service.UserService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/users")
public class UserController {
    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    ApiResponse<UserVO> me(HttpServletRequest request) {
        return ApiResponse.ok(userService.me(request));
    }

    @GetMapping
    ApiResponse<List<UserVO>> list() {
        return ApiResponse.ok(userService.list());
    }

    @PostMapping
    ApiResponse<Map<String, Object>> create(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        long id = userService.create(body, request);
        return ApiResponse.ok("用户创建成功", Map.of("userId", id));
    }

    @PostMapping("/batch")
    ApiResponse<List<Map<String, Object>>> batchCreate(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        List<Map<String, Object>> results = userService.batchCreate(body, request);
        return ApiResponse.ok("批量创建完成，成功 " + results.size() + " 个用户", results);
    }

    @PutMapping("/{id}")
    ApiResponse<LoginResponse> update(@PathVariable long id, @RequestBody Map<String, Object> body, HttpServletRequest request) {
        return ApiResponse.ok("修改成功", userService.update(id, body, request));
    }

    @DeleteMapping("/{id}")
    ApiResponse<Void> delete(@PathVariable long id, HttpServletRequest request) {
        userService.delete(id, request);
        return ApiResponse.ok("删除成功", null);
    }

    @PostMapping("/{id}/reset-password")
    ApiResponse<Void> resetPassword(@PathVariable long id, HttpServletRequest request) {
        userService.resetPassword(id, request);
        return ApiResponse.ok("密码已重置为 123456", null);
    }
}

package edu.nju.jap.service;

import edu.nju.jap.common.MapBodyUtils;
import edu.nju.jap.mapper.SysUserMapper;
import edu.nju.jap.mapper.EmailRecoveryTokenMapper;
import edu.nju.jap.mapper.TaskMapper;
import edu.nju.jap.model.dto.response.LoginResponse;
import edu.nju.jap.model.dto.response.UserVO;
import edu.nju.jap.model.entity.User;
import edu.nju.jap.model.po.SysUser;
import edu.nju.jap.service.support.CurrentUserService;
import edu.nju.jap.service.support.DomainConverter;
import edu.nju.jap.service.support.JwtService;
import edu.nju.jap.service.support.PasswordService;
import edu.nju.jap.service.support.TaskStageSyncService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
public class UserService {
    private static final String RESET_PASSWORD = "123456";
    private static final int MAX_AVATAR_LENGTH = 280_000;
    private static final Pattern AVATAR_PRESET_PATTERN = Pattern.compile("^preset:[0-5]$");
    private static final Pattern AVATAR_DATA_URL_PATTERN = Pattern.compile("^data:image/(png|jpeg|jpg|webp|gif);base64,[A-Za-z0-9+/=]+$");
    private final SysUserMapper sysUserMapper;
    private final TaskMapper taskMapper;
    private final TaskStageSyncService taskStageSyncService;
    private final CurrentUserService currentUserService;
    private final PasswordService passwordService;
    private final JwtService jwtService;
    private final EmailRecoveryTokenMapper recoveryTokens;
    private final Clock clock;

    public UserService(SysUserMapper sysUserMapper, TaskMapper taskMapper,
                       TaskStageSyncService taskStageSyncService, CurrentUserService currentUserService,
                       PasswordService passwordService, JwtService jwtService,
                       EmailRecoveryTokenMapper recoveryTokens, Clock clock) {
        this.sysUserMapper = sysUserMapper;
        this.taskMapper = taskMapper;
        this.taskStageSyncService = taskStageSyncService;
        this.currentUserService = currentUserService;
        this.passwordService = passwordService;
        this.jwtService = jwtService;
        this.recoveryTokens = recoveryTokens;
        this.clock = clock;
    }

    public UserVO me(HttpServletRequest request) {
        return UserVO.from(currentUserService.requireCurrent(request));
    }

    public List<UserVO> list() {
        return sysUserMapper.selectAll().stream()
                .filter(po -> po.getIsDeleted() == null || po.getIsDeleted() != 1)
                .map(po -> DomainConverter.toUser(po))
                .map(UserVO::from)
                .toList();
    }

    @Transactional
    public long create(Map<String, Object> body, HttpServletRequest request) {
        requireAdmin(request);
        String username = requiredUsername(MapBodyUtils.text(body, "username", ""));
        SysUser existing = sysUserMapper.selectByUsername(username);
        if (existing != null) {
            existing = requireLockedPo(existing.getId());
            if (existing.getIsDeleted() != null && existing.getIsDeleted() == 1) {
                clearRecovery(existing.getId());
                existing.setRealName(MapBodyUtils.text(body, "realName", existing.getRealName()));
                existing.setRole(MapBodyUtils.text(body, "role", existing.getRole()));
                existing.setCanCreateTask("creator".equals(existing.getRole()) ? 1 : 0);
                existing.setStatus(1);
                existing.setIsDeleted(0);
                sysUserMapper.update(existing);
                sysUserMapper.updatePassword(existing.getId(), passwordService.hash(password(body, "123456")));
                syncUserTasks(existing.getId());
                return existing.getId();
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "账号已存在");
        }
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPasswordHash(passwordService.hash(password(body, "123456")));
        user.setRealName(MapBodyUtils.text(body, "realName", "新用户"));
        user.setRole(MapBodyUtils.text(body, "role", "user"));
        user.setCanCreateTask("creator".equals(user.getRole()) ? 1 : 0);
        user.setStatus(1);
        user.setIsDeleted(0);
        sysUserMapper.insert(user);
        return user.getId();
    }

    @Transactional
    public LoginResponse update(long id, Map<String, Object> body, HttpServletRequest request) {
        User actor = currentUserService.requireCurrent(request);
        boolean admin = actor != null && "admin".equalsIgnoreCase(actor.role);
        if (!admin && (actor == null || actor.id != id)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "无权修改该用户");
        }
        SysUser old = requireLockedPo(id);
        // Admission may have preceded a reset or deletion while this request waited.
        // Check before this request's own password change increments the version.
        if (actor.id == id && (Integer.valueOf(1).equals(old.getIsDeleted())
                || actor.credentialVersion != (old.getCredentialVersion() == null ? 0 : old.getCredentialVersion()))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "登录已过期");
        }
        if (!admin && body.keySet().stream().anyMatch(key -> !"realName".equals(key) && !"password".equals(key) && !"avatar".equals(key))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅可修改自己的姓名、头像和密码");
        }
        if (admin) {
            String username = requiredUsername(MapBodyUtils.text(body, "username", old.getUsername()));
            ensureUsernameAvailable(username, id);
            old.setUsername(username);
            old.setRole(MapBodyUtils.text(body, "role", old.getRole()));
            old.setCanCreateTask("creator".equals(old.getRole()) ? 1 : 0);
            String statusText = MapBodyUtils.text(body, "status", old.getStatus() == 1 ? "在线" : "离线");
            old.setStatus("在线".equals(statusText) ? 1 : 0);
        }
        old.setRealName(MapBodyUtils.text(body, "realName", old.getRealName()));
        if (body.containsKey("avatar")) {
            old.setAvatar(normalizeAvatar(body.get("avatar")));
        }
        sysUserMapper.update(old);
        String newPassword = MapBodyUtils.text(body, "password", "");
        if (!newPassword.isBlank()) {
            validatePassword(newPassword);
            sysUserMapper.updatePassword(id, passwordService.hash(newPassword));
            invalidateRecovery(id);
        }
        if (actor.id != id) return null;
        User updated = DomainConverter.toUser(requirePo(id));
        return new LoginResponse(jwtService.renewToken(updated, request.getHeader("Authorization")), UserVO.from(updated));
    }

    private String normalizeAvatar(Object raw) {
        if (raw == null) return null;
        String value = String.valueOf(raw).trim();
        if (value.isEmpty()) return null;
        if (AVATAR_PRESET_PATTERN.matcher(value).matches()) {
            return value;
        }
        if (value.length() > MAX_AVATAR_LENGTH || !AVATAR_DATA_URL_PATTERN.matcher(value).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "头像格式不支持或图片过大，请上传 200KB 以内的常见图片");
        }
        return value;
    }

    private void syncUserTasks(long userId) {
        List<edu.nju.jap.model.po.Task> tasks = taskMapper.selectByUserId(userId);
        for (edu.nju.jap.model.po.Task t : tasks) {
            taskStageSyncService.syncTasksExcludingUser(t.getId(), userId);
        }
    }

    @Transactional
    public void delete(long id, HttpServletRequest request) {
        requireAdmin(request);
        if (sysUserMapper.selectByIdForUpdate(id) == null) return;
        clearRecovery(id);
        sysUserMapper.deleteById(id);
    }

    @Transactional
    public void resetPassword(long id, HttpServletRequest request) {
        requireAdmin(request);
        SysUser user = requireLockedPo(id);
        if (user.getIsDeleted() != null && user.getIsDeleted() == 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在");
        }
        if (sysUserMapper.updatePassword(id, passwordService.hash(RESET_PASSWORD)) != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在");
        }
        invalidateRecovery(id);
    }

    public User requireUser(long id) {
        return DomainConverter.toUser(requirePo(id));
    }

    private SysUser requirePo(long id) {
        SysUser user = sysUserMapper.selectById(id);
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在");
        }
        return user;
    }

    private SysUser requireLockedPo(long id) {
        SysUser user = sysUserMapper.selectByIdForUpdate(id);
        if (user == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在");
        }
        return user;
    }

    private void clearRecovery(long id) {
        sysUserMapper.updateEmail(id, null);
        invalidateRecovery(id);
    }

    private void invalidateRecovery(long id) {
        recoveryTokens.invalidateAll(id, LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC));
    }

    @Transactional
    public List<Map<String, Object>> batchCreate(Map<String, Object> body, HttpServletRequest request) {
        requireAdmin(request);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> users = (List<Map<String, Object>>) body.get("users");
        if (users == null || users.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请至少提供一个用户");
        }
        String defaultRole = MapBodyUtils.text(body, "role", "user");
        String defaultPassword = password(body, "123456");
        List<Map<String, Object>> results = new ArrayList<>();
        for (Map<String, Object> entry : users) {
            String username = MapBodyUtils.text(entry, "username", "").trim();
            String realName = MapBodyUtils.text(entry, "realName", "").trim();
            if (username.isEmpty()) continue;
            username = requiredUsername(username);
            SysUser existing = sysUserMapper.selectByUsername(username);
            if (existing != null) {
                existing = requireLockedPo(existing.getId());
                if (existing.getIsDeleted() != null && existing.getIsDeleted() == 1) {
                    clearRecovery(existing.getId());
                    existing.setRealName(realName.isEmpty() ? username : realName);
                    existing.setRole(defaultRole);
                    existing.setCanCreateTask("creator".equals(defaultRole) ? 1 : 0);
                    existing.setStatus(1);
                    existing.setIsDeleted(0);
                    sysUserMapper.update(existing);
                    sysUserMapper.updatePassword(existing.getId(), passwordService.hash(defaultPassword));
                    syncUserTasks(existing.getId());
                    results.add(Map.of("id", existing.getId(), "username", username, "realName", realName));
                }
                continue;
            }
            SysUser user = new SysUser();
            user.setUsername(username);
            user.setPasswordHash(passwordService.hash(defaultPassword));
            user.setRealName(realName.isEmpty() ? username : realName);
            user.setRole(defaultRole);
            user.setCanCreateTask("creator".equals(defaultRole) ? 1 : 0);
            user.setStatus(1);
            user.setIsDeleted(0);
            sysUserMapper.insert(user);
            results.add(Map.of("id", user.getId(), "username", username, "realName", realName));
        }
        return results;
    }

    private void requireAdmin(HttpServletRequest request) {
        User actor = currentUserService.requireCurrent(request);
        if (actor == null || !"admin".equalsIgnoreCase(actor.role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅管理员可执行此操作");
        }
    }

    private String requiredUsername(String value) {
        String username = value == null ? "" : value.trim();
        if (username.isEmpty() || username.length() > 50) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "账号不能为空且不能超过50个字符");
        }
        return username;
    }

    private void ensureUsernameAvailable(String username, long selfId) {
        SysUser byUsername = sysUserMapper.selectByUsername(username);
        if (byUsername != null && byUsername.getId() != selfId) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "账号已被使用");
        }
    }

    private String password(Map<String, Object> body, String fallback) {
        String value = MapBodyUtils.text(body, "password", fallback);
        validatePassword(value);
        return value;
    }

    private void validatePassword(String value) {
        if (value == null || value.isBlank() || value.length() > 128) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密码不能为空且不能超过128个字符");
        }
    }
}

package edu.nju.jap.service;

import edu.nju.jap.mapper.SysUserMapper;
import edu.nju.jap.model.dto.request.LoginRequest;
import edu.nju.jap.model.dto.response.LoginResponse;
import edu.nju.jap.model.dto.response.UserVO;
import edu.nju.jap.model.entity.User;
import edu.nju.jap.model.po.SysUser;
import edu.nju.jap.service.support.JwtService;
import edu.nju.jap.service.support.DomainConverter;
import edu.nju.jap.service.support.CurrentUserService;
import edu.nju.jap.service.support.PasswordService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AuthService {
    @Transactional
    public void register(java.util.Map<String, Object> body) {
        String username = String.valueOf(body.getOrDefault("username", "")).trim();
        String name = String.valueOf(body.getOrDefault("realName", "")).trim();
        String password = String.valueOf(body.getOrDefault("password", ""));
        if (!username.matches("[A-Za-z0-9_]{3,50}") || name.isEmpty() || name.length() > 64)
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "账号须为3—50位字母、数字或下划线，并填写姓名");
        if (password.length() < 8 || password.length() > 128 || !password.equals(body.get("confirmPassword")))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "密码须为8—128位，且两次输入一致");
        if (sysUserMapper.selectByUsername(username) != null)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "账号已存在");
        SysUser user = new SysUser();
        user.setUsername(username); user.setRealName(name);
        user.setPasswordHash(passwordService.hash(password));
        user.setRole("user"); user.setCanCreateTask(0); user.setStatus(0); user.setIsDeleted(0);
        try { sysUserMapper.insert(user); }
        catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "账号已存在");
        }
    }
    private final SysUserMapper sysUserMapper;
    private final JwtService jwtService;
    private final CurrentUserService currentUserService;
    private final PasswordService passwordService;

    public AuthService(SysUserMapper sysUserMapper, JwtService jwtService, CurrentUserService currentUserService,
                       PasswordService passwordService) {
        this.sysUserMapper = sysUserMapper;
        this.jwtService = jwtService;
        this.currentUserService = currentUserService;
        this.passwordService = passwordService;
    }

    @Transactional
    public LoginResponse login(LoginRequest request) {
        SysUser po = sysUserMapper.selectByUsername(request.username());
        if (po == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "用户名或密码错误");
        }
        String stored = po.getPasswordHash();
        if (!passwordService.matches(request.password(), stored)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "用户名或密码错误");
        }
        if (po.getIsDeleted() != null && po.getIsDeleted() == 1) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "该账号已被注销");
        }
        if (po.getId() == null) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "用户数据异常：缺少 id");
        }
        if (passwordService.needsUpgrade(stored)) {
            String upgraded = passwordService.hash(request.password());
            // Hashing may overlap a reset/change. Recheck the current row under the same
            // account lock used by credential writers before upgrading or issuing a session.
            po = sysUserMapper.selectByIdForUpdate(po.getId());
            if (po == null || Integer.valueOf(1).equals(po.getIsDeleted())
                    || !passwordService.matches(request.password(), po.getPasswordHash())) {
                throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "用户名或密码错误");
            }
            if (passwordService.needsUpgrade(po.getPasswordHash())) {
                sysUserMapper.rehashPassword(po.getId(), upgraded);
            }
        }
        User user = DomainConverter.toUser(po);
        sysUserMapper.updateOnline(po.getId());
        String token = jwtService.issueToken(user, request.isRememberMe());
        return new LoginResponse(token, UserVO.from(user));
    }

    public void logout(HttpServletRequest request) {
        User user = currentUserService.requireCurrent(request);
        if (user != null) {
            sysUserMapper.updateOffline(user.id);
        }
    }
}

package edu.nju.jap.service.support;

import edu.nju.jap.config.JwtProperties;
import edu.nju.jap.mapper.SysUserMapper;
import edu.nju.jap.model.entity.User;
import edu.nju.jap.model.po.SysUser;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

@Service
public class JwtService {
    private final SecretKey signingKey;
    private final long expirationHours;
    private final long rememberMeExpirationHours;
    private final SysUserMapper sysUserMapper;

    public JwtService(JwtProperties jwtProperties, SysUserMapper sysUserMapper) {
        byte[] secretBytes = jwtProperties.getSecret().getBytes(StandardCharsets.UTF_8);
        if (secretBytes.length < 32) {
            throw new IllegalStateException("jap.jwt.secret 长度至少 32 字节");
        }
        this.signingKey = Keys.hmacShaKeyFor(secretBytes);
        this.expirationHours = jwtProperties.getExpirationHours();
        this.rememberMeExpirationHours = jwtProperties.getRememberMeExpirationHours();
        this.sysUserMapper = sysUserMapper;
    }

    public String issueToken(User user) {
        return issueToken(user, false);
    }

    public String issueToken(User user, boolean rememberMe) {
        Instant now = Instant.now();
        long hours = rememberMe ? rememberMeExpirationHours : expirationHours;
        return issueToken(user, Date.from(now.plus(hours, ChronoUnit.HOURS)));
    }

    public String renewToken(User user, String authorization) {
        String token = extractBearerToken(authorization);
        Claims claims = token == null ? null : parseClaims(token);
        if (claims == null || !String.valueOf(user.id).equals(claims.getSubject())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "登录已过期");
        }
        return issueToken(user, claims.getExpiration());
    }

    private String issueToken(User user, Date expiresAt) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(String.valueOf(user.id))
                .claim("username", user.username)
                .claim("role", user.role)
                .claim("canCreateTask", user.canCreateTask)
                .claim("credentialVersion", user.credentialVersion)
                .issuedAt(Date.from(now))
                .expiration(expiresAt)
                .signWith(signingKey)
                .compact();
    }

    public User resolveUser(String authorization) {
        String token = extractBearerToken(authorization);
        if (token == null) {
            return null;
        }
        Claims claims = parseClaims(token);
        Long userId = claims == null ? null : parseUserId(claims);
        if (userId == null) {
            return null;
        }
        SysUser po = sysUserMapper.selectById(userId);
        if (po == null || (po.getIsDeleted() != null && po.getIsDeleted() == 1)) {
            return null;
        }
        int tokenVersion = claims.get("credentialVersion", Integer.class) == null
                ? 0 : claims.get("credentialVersion", Integer.class);
        int currentVersion = po.getCredentialVersion() == null ? 0 : po.getCredentialVersion();
        if (tokenVersion != currentVersion) return null;
        sysUserMapper.updateOnline(userId);
        return DomainConverter.toUser(po);
    }

    private String extractBearerToken(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return null;
        }
        String token = authorization.substring(7).trim();
        return token.isEmpty() ? null : token;
    }

    private Claims parseClaims(String token) {
        try {
            return Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (JwtException ex) {
            return null;
        }
    }

    private Long parseUserId(Claims claims) {
        try {
            return Long.parseLong(claims.getSubject());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}

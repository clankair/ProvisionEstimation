package com.township.accrual.service;

import com.township.accrual.common.BizException;
import com.township.accrual.repository.UserRepository;
import com.township.accrual.security.CurrentUser;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final LogService logService;
    private final BCryptPasswordEncoder encoder;
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final long ttlMillis;

    public AuthService(UserRepository userRepository,
                       LogService logService,
                       BCryptPasswordEncoder encoder,
                       @Value("${accrual.auth.token-ttl-minutes:720}") long ttlMinutes) {
        this.userRepository = userRepository;
        this.logService = logService;
        this.encoder = encoder;
        this.ttlMillis = ttlMinutes * 60_000L;
    }

    private record Session(Long userId, long expireAt) {
    }

    public Map<String, Object> login(String username, String password) {
        if (username == null || username.isBlank()) {
            throw new BizException("请输入登录账号");
        }
        Map<String, Object> row = userRepository.findByUsernameWithPassword(username.trim());
        if (row == null) {
            logService.record("AUTH", "LOGIN", username, "/api/auth/login", "POST", null, "FAIL", "账号不存在");
            throw new BizException("账号不存在");
        }
        if (((Number) row.get("status")).intValue() != 1) {
            logService.record("AUTH", "LOGIN", username, "/api/auth/login", "POST", null, "FAIL", "账号已停用");
            throw new BizException("账号已停用，请联系系统管理员");
        }
        String hash = String.valueOf(row.get("password_hash"));
        if (password == null || password.isEmpty() || !encoder.matches(password, hash)) {
            logService.record("AUTH", "LOGIN", username, "/api/auth/login", "POST", null, "FAIL", "账号或密码错误");
            throw new BizException("账号或密码错误");
        }
        String token = UUID.randomUUID().toString().replace("-", "");
        Long userId = ((Number) row.get("id")).longValue();
        sessions.put(token, new Session(userId, Instant.now().toEpochMilli() + ttlMillis));
        userRepository.touchLogin(userId);

        Map<String, Object> user = toSessionUser(row);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("token", token);
        result.put("user", user);
        logService.record("AUTH", "LOGIN", username, "/api/auth/login", "POST", null, "SUCCESS", "登录成功");
        return result;
    }

    public void logout(String token, CurrentUser user) {
        if (token != null) {
            sessions.remove(token);
        }
        if (user != null) {
            logService.record("AUTH", "LOGOUT", user.username(), "/api/auth/logout", "POST", null, "SUCCESS", "退出登录");
        }
    }

    public CurrentUser resolve(String token) {
        if (token == null) {
            return null;
        }
        Session session = sessions.get(token);
        if (session == null) {
            return null;
        }
        if (session.expireAt() < Instant.now().toEpochMilli()) {
            sessions.remove(token);
            return null;
        }
        sessions.put(token, new Session(session.userId(), Instant.now().toEpochMilli() + ttlMillis));
        Map<String, Object> row = userRepository.findById(session.userId());
        if (row == null || ((Number) row.get("status")).intValue() != 1) {
            return null;
        }
        return toCurrentUser(row);
    }

    public Map<String, Object> me(CurrentUser user) {
        Map<String, Object> row = userRepository.findById(user.id());
        return row == null ? null : toSessionUser(row);
    }

    public Map<String, Object> toSessionUser(Map<String, Object> row) {
        Map<String, Object> user = new LinkedHashMap<>();
        user.put("id", row.get("id"));
        user.put("username", row.get("username"));
        user.put("real_name", row.get("real_name"));
        user.put("role_code", row.get("role_code"));
        user.put("role_name", row.get("role_name"));
        user.put("branch_id", row.get("branch_id"));
        user.put("branch_name", row.get("branch_name"));
        user.put("status", row.get("status"));
        return user;
    }

    private CurrentUser toCurrentUser(Map<String, Object> row) {
        return new CurrentUser(
                ((Number) row.get("id")).longValue(),
                String.valueOf(row.get("username")),
                String.valueOf(row.get("real_name")),
                String.valueOf(row.get("role_code")),
                row.get("branch_id") == null ? null : ((Number) row.get("branch_id")).longValue(),
                String.valueOf(row.get("data_scope")));
    }

    public List<Map<String, Object>> roles() {
        return userRepository.findRoles();
    }
}

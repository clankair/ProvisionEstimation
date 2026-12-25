package com.township.accrual.security;

import com.township.accrual.service.AuthService;
import com.township.accrual.service.LogService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * 登录校验 + 接口级角色权限 + 数据范围（单位）拦截。
 * 越权访问统一返回 403 并写入 sys_oper_log（result_code = DENIED）。
 */
public class AuthInterceptor implements HandlerInterceptor {

    private static final Set<String> SYS = Set.of("SYS_ADMIN");
    private static final Set<String> CITY_AND_SYS = Set.of("SYS_ADMIN", "CITY_ADMIN");
    private static final Set<String> ALL = Set.of("SYS_ADMIN", "CITY_ADMIN", "BRANCH_USER");
    private static final Set<String> TARGET_WRITERS = Set.of("SYS_ADMIN", "BRANCH_USER");

    private final AuthService authService;
    private final LogService logService;

    public AuthInterceptor(AuthService authService, LogService logService) {
        this.authService = authService;
        this.logService = logService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String path = request.getRequestURI();
        if (path.equals("/api/auth/login")) {
            return true;
        }
        String token = extractToken(request);
        CurrentUser user = authService.resolve(token);
        if (user == null) {
            writeJson(response, 401, "未登录或登录已过期，请重新登录");
            return false;
        }
        AuthContext.set(user, token, request);

        String method = request.getMethod().toUpperCase();
        Set<String> allowed = allowedRoles(method, path);
        if (allowed != null && !allowed.contains(user.roleCode())) {
            logService.record(moduleOf(path), "DENIED", null, path, method, null, "DENIED",
                    "角色 " + user.roleCode() + " 无权访问 " + method + " " + path);
            AuthContext.clear();
            writeJson(response, 403, "当前角色无权执行该操作（越权访问已记录）");
            return false;
        }
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        AuthContext.clear();
    }

    private Set<String> allowedRoles(String method, String path) {
        if (path.startsWith("/api/auth/")) {
            return ALL;
        }
        if (path.startsWith("/api/rule")) {
            return SYS;
        }
        if (path.startsWith("/api/user") || path.startsWith("/api/log")) {
            return SYS;
        }
        if (path.startsWith("/api/branch") || path.startsWith("/api/metric") || path.startsWith("/api/period")) {
            return "GET".equals(method) ? ALL : SYS;
        }
        if (path.startsWith("/api/role")) {
            return ALL;
        }
        if (path.startsWith("/api/actual")) {
            return CITY_AND_SYS;
        }
        if (path.startsWith("/api/target")) {
            return "GET".equals(method) ? ALL : TARGET_WRITERS;
        }
        if (path.startsWith("/api/import") || path.startsWith("/api/result")
                || path.startsWith("/api/dashboard")) {
            return ALL;
        }
        return null;
    }

    private String moduleOf(String path) {
        if (path.startsWith("/api/target")) return "TARGET";
        if (path.startsWith("/api/actual")) return "ACTUAL";
        if (path.startsWith("/api/rule")) return "RULE";
        if (path.startsWith("/api/result") || path.startsWith("/api/dashboard")) return "RESULT";
        if (path.startsWith("/api/import")) return "IMPORT";
        if (path.startsWith("/api/auth")) return "AUTH";
        if (path.startsWith("/api/log")) return "LOG";
        if (path.startsWith("/api/user") || path.startsWith("/api/branch")
                || path.startsWith("/api/metric") || path.startsWith("/api/period")
                || path.startsWith("/api/role")) return "USER";
        return "SYSTEM";
    }

    private String extractToken(HttpServletRequest request) {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            return header.substring(7).trim();
        }
        String token = request.getParameter("token");
        return token == null || token.isBlank() ? null : token.trim();
    }

    private void writeJson(HttpServletResponse response, int status, String message) throws Exception {
        response.setStatus(status);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"status\":" + status + ",\"message\":\"" + message + "\"}");
    }
}

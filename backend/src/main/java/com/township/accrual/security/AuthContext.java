package com.township.accrual.security;

import jakarta.servlet.http.HttpServletRequest;

/**
 * 当前请求的用户与客户端信息。
 */
public final class AuthContext {

    private static final ThreadLocal<CurrentUser> USER = new ThreadLocal<>();
    private static final ThreadLocal<String> TOKEN = new ThreadLocal<>();
    private static final ThreadLocal<HttpServletRequest> REQUEST = new ThreadLocal<>();

    private AuthContext() {
    }

    public static void set(CurrentUser user, String token, HttpServletRequest request) {
        USER.set(user);
        TOKEN.set(token);
        REQUEST.set(request);
    }

    public static CurrentUser user() {
        return USER.get();
    }

    public static String token() {
        return TOKEN.get();
    }

    public static HttpServletRequest request() {
        return REQUEST.get();
    }

    public static String clientIp() {
        HttpServletRequest req = REQUEST.get();
        if (req == null) {
            return null;
        }
        String ip = req.getHeader("X-Forwarded-For");
        if (ip != null && !ip.isBlank()) {
            return ip.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }

    public static void clear() {
        USER.remove();
        TOKEN.remove();
        REQUEST.remove();
    }
}

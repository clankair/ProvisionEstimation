package com.township.accrual.service;

import com.township.accrual.repository.LogRepository;
import com.township.accrual.security.AuthContext;
import com.township.accrual.security.CurrentUser;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 操作日志：登录、录入、导入、测算、导出、越权拦截均在此留痕。
 */
@Service
public class LogService {

    private final LogRepository logRepository;

    public LogService(LogRepository logRepository) {
        this.logRepository = logRepository;
    }

    public void record(String module, String action, String bizKey, String uri, String method,
                       String params, String resultCode, String resultMsg) {
        CurrentUser user = AuthContext.user();
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("userId", user == null ? null : user.id());
        row.put("username", user == null ? null : user.username());
        row.put("roleCode", user == null ? null : user.roleCode());
        row.put("module", module);
        row.put("action", action);
        row.put("bizKey", bizKey);
        row.put("requestUri", uri);
        row.put("httpMethod", method);
        row.put("requestParams", params);
        row.put("resultCode", resultCode);
        row.put("resultMsg", resultMsg == null ? null : truncate(resultMsg, 480));
        row.put("clientIp", AuthContext.clientIp());
        row.put("costMs", 0);
        logRepository.insert(row);
    }

    public void success(String module, String action, String bizKey, String msg) {
        record(module, action, bizKey, currentUri(), currentMethod(), null, "SUCCESS", msg);
    }

    public void denied(String module, String action, String bizKey, String msg) {
        record(module, action, bizKey, currentUri(), currentMethod(), null, "DENIED", msg);
    }

    public List<Map<String, Object>> query(String module, String action, String keyword) {
        return logRepository.query(module, action, keyword, 300);
    }

    public List<Map<String, Object>> recent(int limit) {
        return logRepository.recent(limit);
    }

    private String currentUri() {
        return AuthContext.request() == null ? null : AuthContext.request().getRequestURI();
    }

    private String currentMethod() {
        return AuthContext.request() == null ? null : AuthContext.request().getMethod();
    }

    private String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}

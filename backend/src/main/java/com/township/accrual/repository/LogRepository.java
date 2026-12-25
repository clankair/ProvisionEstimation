package com.township.accrual.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
public class LogRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public LogRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void insert(Map<String, Object> log) {
        jdbc.update("""
                        INSERT INTO sys_oper_log (user_id, username, role_code, module, action, biz_key,
                                                  request_uri, http_method, request_params, result_code,
                                                  result_msg, client_ip, cost_ms)
                        VALUES (:userId, :username, :roleCode, :module, :action, :bizKey,
                                :requestUri, :httpMethod, :requestParams, :resultCode,
                                :resultMsg, :clientIp, :costMs)
                        """,
                new MapSqlParameterSource(log));
    }

    public List<Map<String, Object>> query(String module, String action, String keyword, int limit) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, user_id, username, role_code, module, action, biz_key, request_uri, http_method,
                       result_code, result_msg, client_ip, cost_ms,
                       DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s') AS created_at
                FROM sys_oper_log WHERE 1 = 1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (module != null && !module.isBlank()) {
            sql.append(" AND module = :module");
            params.addValue("module", module);
        }
        if (action != null && !action.isBlank()) {
            sql.append(" AND action = :action");
            params.addValue("action", action);
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (username LIKE :kw OR biz_key LIKE :kw OR result_msg LIKE :kw OR request_uri LIKE :kw)");
            params.addValue("kw", "%" + keyword.trim() + "%");
        }
        sql.append(" ORDER BY created_at DESC, id DESC LIMIT :limit");
        params.addValue("limit", limit);
        return jdbc.queryForList(sql.toString(), params);
    }

    public List<Map<String, Object>> recent(int limit) {
        MapSqlParameterSource params = new MapSqlParameterSource("limit", limit);
        return jdbc.queryForList("""
                SELECT id, user_id, username, role_code, module, action, biz_key, request_uri,
                       result_code, result_msg, cost_ms,
                       DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s') AS created_at
                FROM sys_oper_log ORDER BY id DESC LIMIT :limit
                """, params);
    }
}

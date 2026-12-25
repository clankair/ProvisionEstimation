package com.township.accrual.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
public class UserRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public UserRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String BASE_SELECT = """
            SELECT u.id, u.username, u.real_name, u.role_code, u.branch_id, u.status,
                   DATE_FORMAT(u.last_login_at, '%Y-%m-%d %H:%i:%s') AS last_login_at,
                   DATE_FORMAT(u.created_at, '%Y-%m-%d %H:%i:%s')   AS created_at,
                   DATE_FORMAT(u.updated_at, '%Y-%m-%d %H:%i:%s')   AS updated_at,
                   r.role_name, r.data_scope,
                   b.branch_name, b.branch_code
            FROM sys_user u
            JOIN sys_role r ON r.role_code = u.role_code
            LEFT JOIN org_branch b ON b.id = u.branch_id
            """;

    public Map<String, Object> findByUsernameWithPassword(String username) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                BASE_SELECT + " WHERE u.username = :username",
                new MapSqlParameterSource("username", username));
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = new LinkedHashMap<>(rows.get(0));
        Map<String, Object> pwd = jdbc.queryForMap(
                "SELECT password_hash FROM sys_user WHERE username = :username",
                new MapSqlParameterSource("username", username));
        row.put("password_hash", pwd.get("password_hash"));
        return row;
    }

    public Map<String, Object> findById(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                BASE_SELECT + " WHERE u.id = :id", new MapSqlParameterSource("id", id));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Map<String, Object> findByUsername(String username) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                BASE_SELECT + " WHERE u.username = :username",
                new MapSqlParameterSource("username", username));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<Map<String, Object>> findAll() {
        return jdbc.queryForList(BASE_SELECT + " ORDER BY u.id", new MapSqlParameterSource());
    }

    public long count() {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM sys_user", new MapSqlParameterSource(), Long.class);
        return n == null ? 0 : n;
    }

    public void touchLogin(Long id) {
        jdbc.update("UPDATE sys_user SET last_login_at = NOW() WHERE id = :id",
                new MapSqlParameterSource("id", id));
    }

    public void insert(String username, String passwordHash, String realName, String roleCode, Long branchId, int status) {
        jdbc.update("""
                        INSERT INTO sys_user (username, password_hash, real_name, role_code, branch_id, status)
                        VALUES (:username, :pwd, :realName, :roleCode, :branchId, :status)
                        """,
                new MapSqlParameterSource()
                        .addValue("username", username)
                        .addValue("pwd", passwordHash)
                        .addValue("realName", realName)
                        .addValue("roleCode", roleCode)
                        .addValue("branchId", branchId)
                        .addValue("status", status));
    }

    public void update(Long id, String realName, String roleCode, Long branchId, int status, String passwordHash) {
        if (passwordHash == null) {
            jdbc.update("""
                            UPDATE sys_user SET real_name = :realName, role_code = :roleCode,
                                   branch_id = :branchId, status = :status
                            WHERE id = :id
                            """,
                    new MapSqlParameterSource()
                            .addValue("id", id)
                            .addValue("realName", realName)
                            .addValue("roleCode", roleCode)
                            .addValue("branchId", branchId)
                            .addValue("status", status));
        } else {
            jdbc.update("""
                            UPDATE sys_user SET real_name = :realName, role_code = :roleCode,
                                   branch_id = :branchId, status = :status, password_hash = :pwd
                            WHERE id = :id
                            """,
                    new MapSqlParameterSource()
                            .addValue("id", id)
                            .addValue("realName", realName)
                            .addValue("roleCode", roleCode)
                            .addValue("branchId", branchId)
                            .addValue("status", status)
                            .addValue("pwd", passwordHash));
        }
    }

    public List<Map<String, Object>> findRoles() {
        return jdbc.queryForList("""
                SELECT role_code, role_name, data_scope, remark,
                       DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s') AS created_at
                FROM sys_role ORDER BY role_code
                """, new MapSqlParameterSource());
    }

    public String findRoleScope(String roleCode) {
        List<String> scopes = jdbc.queryForList(
                "SELECT data_scope FROM sys_role WHERE role_code = :roleCode",
                new MapSqlParameterSource("roleCode", roleCode), String.class);
        return scopes.isEmpty() ? "SELF" : scopes.get(0);
    }
}

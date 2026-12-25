package com.township.accrual.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class BaseDataRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public BaseDataRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /* ---------------- 组织单位 ---------------- */

    public List<Map<String, Object>> listBranches(boolean includeCity) {
        String sql = """
                SELECT b.id, b.branch_code, b.branch_name, b.parent_code, b.leader_name, b.status,
                       DATE_FORMAT(b.created_at, '%Y-%m-%d %H:%i:%s') AS created_at,
                       DATE_FORMAT(b.updated_at, '%Y-%m-%d %H:%i:%s') AS updated_at
                FROM org_branch b
                """ + (includeCity ? "" : " WHERE b.branch_code <> 'CITY'") + " ORDER BY b.id";
        return jdbc.queryForList(sql, new MapSqlParameterSource());
    }

    public Map<String, Object> findBranch(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, branch_code, branch_name, parent_code, leader_name, status,
                       DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s') AS created_at,
                       DATE_FORMAT(updated_at, '%Y-%m-%d %H:%i:%s') AS updated_at
                FROM org_branch WHERE id = :id
                """, new MapSqlParameterSource("id", id));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Map<String, Object> findBranchByCode(String code) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, branch_code, branch_name, parent_code, leader_name, status
                FROM org_branch WHERE LOWER(branch_code) = LOWER(:code)
                """, new MapSqlParameterSource("code", code));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Map<String, Object> findBranchByName(String name) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, branch_code, branch_name, parent_code, leader_name, status
                FROM org_branch WHERE branch_name = :name
                """, new MapSqlParameterSource("name", name));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public void insertBranch(String code, String name, String parentCode, String leader, int status) {
        jdbc.update("""
                        INSERT INTO org_branch (branch_code, branch_name, parent_code, leader_name, status)
                        VALUES (:code, :name, :parentCode, :leader, :status)
                        """,
                new MapSqlParameterSource()
                        .addValue("code", code)
                        .addValue("name", name)
                        .addValue("parentCode", parentCode)
                        .addValue("leader", leader)
                        .addValue("status", status));
    }

    public void updateBranch(Long id, String name, String leader, int status) {
        jdbc.update("""
                        UPDATE org_branch SET branch_name = :name, leader_name = :leader, status = :status
                        WHERE id = :id
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("name", name)
                        .addValue("leader", leader)
                        .addValue("status", status));
    }

    public Long branchIdByCode(String code) {
        List<Long> ids = jdbc.queryForList(
                "SELECT id FROM org_branch WHERE branch_code = :code",
                new MapSqlParameterSource("code", code), Long.class);
        return ids.isEmpty() ? null : ids.get(0);
    }

    /* ---------------- 指标字典 ---------------- */

    public List<Map<String, Object>> listMetrics(boolean onlyEnabled) {
        String sql = """
                SELECT metric_code, metric_name, unit, value_scale, status, remark,
                       DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s') AS created_at
                FROM acc_metric
                """ + (onlyEnabled ? " WHERE status = 1" : "") + " ORDER BY metric_code";
        return jdbc.queryForList(sql, new MapSqlParameterSource());
    }

    public Map<String, Object> findMetric(String code) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT metric_code, metric_name, unit, value_scale, status, remark
                FROM acc_metric WHERE metric_code = :code
                """, new MapSqlParameterSource("code", code));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Map<String, Object> findMetricByName(String name) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT metric_code, metric_name, unit, value_scale, status, remark
                FROM acc_metric WHERE metric_name = :name
                """, new MapSqlParameterSource("name", name));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public void insertMetric(String code, String name, String unit, int scale, int status, String remark) {
        jdbc.update("""
                        INSERT INTO acc_metric (metric_code, metric_name, unit, value_scale, status, remark)
                        VALUES (:code, :name, :unit, :scale, :status, :remark)
                        """,
                new MapSqlParameterSource()
                        .addValue("code", code)
                        .addValue("name", name)
                        .addValue("unit", unit)
                        .addValue("scale", scale)
                        .addValue("status", status)
                        .addValue("remark", remark));
    }

    public void updateMetric(String code, String name, String unit, int scale, int status, String remark) {
        jdbc.update("""
                        UPDATE acc_metric SET metric_name = :name, unit = :unit, value_scale = :scale,
                               status = :status, remark = :remark
                        WHERE metric_code = :code
                        """,
                new MapSqlParameterSource()
                        .addValue("code", code)
                        .addValue("name", name)
                        .addValue("unit", unit)
                        .addValue("scale", scale)
                        .addValue("status", status)
                        .addValue("remark", remark));
    }

    /* ---------------- 考核期间 ---------------- */

    public List<Map<String, Object>> listPeriods() {
        return jdbc.queryForList("""
                SELECT period, period_name,
                       DATE_FORMAT(start_date, '%Y-%m-%d') AS start_date,
                       DATE_FORMAT(end_date, '%Y-%m-%d')   AS end_date,
                       status,
                       DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s') AS created_at
                FROM acc_period ORDER BY period DESC
                """, new MapSqlParameterSource());
    }

    public Map<String, Object> findPeriod(String period) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT period, period_name,
                       DATE_FORMAT(start_date, '%Y-%m-%d') AS start_date,
                       DATE_FORMAT(end_date, '%Y-%m-%d')   AS end_date,
                       status
                FROM acc_period WHERE period = :period
                """, new MapSqlParameterSource("period", period));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public void insertPeriod(String period, String name, String start, String end, int status) {
        jdbc.update("""
                        INSERT INTO acc_period (period, period_name, start_date, end_date, status)
                        VALUES (:period, :name, :start, :end, :status)
                        """,
                new MapSqlParameterSource()
                        .addValue("period", period)
                        .addValue("name", name)
                        .addValue("start", start)
                        .addValue("end", end)
                        .addValue("status", status));
    }

    public void updatePeriod(String period, String name, String start, String end, int status) {
        jdbc.update("""
                        UPDATE acc_period SET period_name = :name, start_date = :start, end_date = :end, status = :status
                        WHERE period = :period
                        """,
                new MapSqlParameterSource()
                        .addValue("period", period)
                        .addValue("name", name)
                        .addValue("start", start)
                        .addValue("end", end)
                        .addValue("status", status));
    }

    /** 计量单位换算系数：万元 → 元。 */
    public java.math.BigDecimal unitScaleOf(String metricCode) {
        Map<String, Object> metric = findMetric(metricCode);
        if (metric == null) {
            return java.math.BigDecimal.ONE;
        }
        String unit = metric.get("unit") == null ? "" : String.valueOf(metric.get("unit"));
        return "万元".equals(unit) ? new java.math.BigDecimal("10000") : java.math.BigDecimal.ONE;
    }
}

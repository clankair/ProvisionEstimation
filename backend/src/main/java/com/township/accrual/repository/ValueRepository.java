package com.township.accrual.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Repository
public class ValueRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public ValueRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public enum Biz {
        TARGET("acc_target", "target_value", "目标值"),
        ACTUAL("acc_actual", "actual_value", "完成值");

        public final String table;
        public final String valueColumn;
        public final String label;

        Biz(String table, String valueColumn, String label) {
            this.table = table;
            this.valueColumn = valueColumn;
            this.label = label;
        }

        public static Biz of(String code) {
            return "ACTUAL".equalsIgnoreCase(code) ? ACTUAL : TARGET;
        }
    }

    private String selectSql(Biz biz) {
        return """
                SELECT v.id, v.period, v.branch_id, v.metric_code, v.%s AS value, v.%s AS %s,
                       v.batch_id, v.data_source, v.remark, v.created_by,
                       DATE_FORMAT(v.created_at, '%%Y-%%m-%%d %%H:%%i:%%s') AS created_at,
                       DATE_FORMAT(v.updated_at, '%%Y-%%m-%%d %%H:%%i:%%s') AS updated_at,
                       b.branch_name, b.branch_code, m.metric_name, m.unit, ib.batch_no
                FROM %s v
                JOIN org_branch b ON b.id = v.branch_id
                JOIN acc_metric m ON m.metric_code = v.metric_code
                LEFT JOIN imp_batch ib ON ib.id = v.batch_id
                """.formatted(biz.valueColumn, biz.valueColumn, biz.valueColumn, biz.table);
    }

    public List<Map<String, Object>> query(Biz biz, String period, Long branchId, String metricCode,
                                           String keyword, String dataSource) {
        StringBuilder sql = new StringBuilder(selectSql(biz)).append(" WHERE 1 = 1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (period != null && !period.isBlank()) {
            sql.append(" AND v.period = :period");
            params.addValue("period", period);
        }
        if (branchId != null) {
            sql.append(" AND v.branch_id = :branchId");
            params.addValue("branchId", branchId);
        }
        if (metricCode != null && !metricCode.isBlank()) {
            sql.append(" AND v.metric_code = :metricCode");
            params.addValue("metricCode", metricCode);
        }
        if (dataSource != null && !dataSource.isBlank()) {
            sql.append(" AND v.data_source = :dataSource");
            params.addValue("dataSource", dataSource);
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (b.branch_name LIKE :kw OR b.branch_code LIKE :kw OR m.metric_name LIKE :kw)");
            params.addValue("kw", "%" + keyword.trim() + "%");
        }
        sql.append(" ORDER BY v.branch_id, v.metric_code");
        return jdbc.queryForList(sql.toString(), params);
    }

    public Map<String, Object> findById(Biz biz, Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                selectSql(biz) + " WHERE v.id = :id", new MapSqlParameterSource("id", id));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Map<String, Object> findOne(Biz biz, String period, Long branchId, String metricCode) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                selectSql(biz) + " WHERE v.period = :period AND v.branch_id = :branchId AND v.metric_code = :metricCode",
                new MapSqlParameterSource()
                        .addValue("period", period)
                        .addValue("branchId", branchId)
                        .addValue("metricCode", metricCode));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public void upsert(Biz biz, String period, Long branchId, String metricCode, BigDecimal value,
                       String dataSource, String remark, Long batchId, Long operatorId) {
        String sql = """
                INSERT INTO %s (period, branch_id, metric_code, %s, batch_id, data_source, remark, created_by)
                VALUES (:period, :branchId, :metricCode, :value, :batchId, :dataSource, :remark, :operator)
                ON DUPLICATE KEY UPDATE %s = VALUES(%s), batch_id = VALUES(batch_id),
                        data_source = VALUES(data_source), remark = VALUES(remark)
                """.formatted(biz.table, biz.valueColumn, biz.valueColumn, biz.valueColumn);
        jdbc.update(sql, new MapSqlParameterSource()
                .addValue("period", period)
                .addValue("branchId", branchId)
                .addValue("metricCode", metricCode)
                .addValue("value", value)
                .addValue("batchId", batchId)
                .addValue("dataSource", dataSource)
                .addValue("remark", remark)
                .addValue("operator", operatorId));
    }

    public void delete(Biz biz, Long id) {
        jdbc.update("DELETE FROM " + biz.table + " WHERE id = :id", new MapSqlParameterSource("id", id));
    }

    public Map<String, Object> findRaw(Biz biz, String period, Long branchId, String metricCode) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, period, branch_id, metric_code, " + biz.valueColumn + " AS value FROM " + biz.table +
                        " WHERE period = :period AND branch_id = :branchId AND metric_code = :metricCode",
                new MapSqlParameterSource()
                        .addValue("period", period)
                        .addValue("branchId", branchId)
                        .addValue("metricCode", metricCode));
        return rows.isEmpty() ? null : rows.get(0);
    }
}

package com.township.accrual.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class ResultRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public ResultRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String SELECT = """
            SELECT r.id, r.period, r.branch_id, r.metric_code, r.rule_id, r.rule_code, r.rule_version,
                   r.target_value, r.actual_value, r.completion_rate, r.base_amount, r.tier_amount,
                   r.cap_amount, r.floor_amount, r.veto_flag, r.final_amount,
                   CAST(r.calc_detail AS CHAR) AS calc_detail,
                   r.calc_batch_no, r.calc_by,
                   DATE_FORMAT(r.calc_time, '%Y-%m-%d %H:%i:%s') AS calc_time,
                   b.branch_name, b.branch_code, m.metric_name, m.unit
            FROM acc_result r
            JOIN org_branch b ON b.id = r.branch_id
            JOIN acc_metric m ON m.metric_code = r.metric_code
            """;

    public List<Map<String, Object>> query(String period, Long branchId, String metricCode,
                                           String keyword, boolean vetoOnly) {
        StringBuilder sql = new StringBuilder(SELECT).append(" WHERE 1 = 1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (period != null && !period.isBlank()) {
            sql.append(" AND r.period = :period");
            params.addValue("period", period);
        }
        if (branchId != null) {
            sql.append(" AND r.branch_id = :branchId");
            params.addValue("branchId", branchId);
        }
        if (metricCode != null && !metricCode.isBlank()) {
            sql.append(" AND r.metric_code = :metricCode");
            params.addValue("metricCode", metricCode);
        }
        if (vetoOnly) {
            sql.append(" AND r.veto_flag = 1");
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (b.branch_name LIKE :kw OR b.branch_code LIKE :kw OR m.metric_name LIKE :kw)");
            params.addValue("kw", "%" + keyword.trim() + "%");
        }
        sql.append(" ORDER BY r.final_amount DESC, b.id, m.metric_code");
        return jdbc.queryForList(sql.toString(), params);
    }

    public void upsert(Map<String, Object> r) {
        jdbc.update("""
                        INSERT INTO acc_result (period, branch_id, metric_code, rule_id, rule_code, rule_version,
                                                target_value, actual_value, completion_rate, base_amount, tier_amount,
                                                cap_amount, floor_amount, veto_flag, final_amount, calc_detail,
                                                calc_batch_no, calc_by)
                        VALUES (:period, :branchId, :metricCode, :ruleId, :ruleCode, :ruleVersion,
                                :targetValue, :actualValue, :completionRate, :baseAmount, :tierAmount,
                                :capAmount, :floorAmount, :vetoFlag, :finalAmount, :calcDetail,
                                :batchNo, :calcBy)
                        ON DUPLICATE KEY UPDATE rule_id = VALUES(rule_id), rule_code = VALUES(rule_code),
                                rule_version = VALUES(rule_version), target_value = VALUES(target_value),
                                actual_value = VALUES(actual_value), completion_rate = VALUES(completion_rate),
                                base_amount = VALUES(base_amount), tier_amount = VALUES(tier_amount),
                                cap_amount = VALUES(cap_amount), floor_amount = VALUES(floor_amount),
                                veto_flag = VALUES(veto_flag), final_amount = VALUES(final_amount),
                                calc_detail = VALUES(calc_detail), calc_batch_no = VALUES(calc_batch_no),
                                calc_by = VALUES(calc_by), calc_time = NOW()
                        """,
                new MapSqlParameterSource(r));
    }

    /** 按期间（及可选单位）清理旧结果，保证重算覆盖语义。 */
    public int deleteByPeriod(String period, Long branchId) {
        MapSqlParameterSource params = new MapSqlParameterSource("period", period);
        String sql = "DELETE FROM acc_result WHERE period = :period";
        if (branchId != null) {
            sql += " AND branch_id = :branchId";
            params.addValue("branchId", branchId);
        }
        return jdbc.update(sql, params);
    }

    public List<Map<String, Object>> trend(Long branchId) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String sql = "SELECT period, SUM(final_amount) AS amount FROM acc_result";
        if (branchId != null) {
            sql += " WHERE branch_id = :branchId";
            params.addValue("branchId", branchId);
        }
        sql += " GROUP BY period ORDER BY period";
        return jdbc.queryForList(sql, params);
    }
}

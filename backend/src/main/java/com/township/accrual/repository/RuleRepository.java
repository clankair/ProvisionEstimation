package com.township.accrual.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
public class RuleRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public RuleRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String RULE_SELECT = """
            SELECT r.id, r.rule_code, r.version, r.rule_name, r.metric_code, r.start_period, r.end_period,
                   r.calc_mode, r.base_type, r.base_amount, r.tier_field, r.cap_amount, r.floor_amount,
                   r.veto_enabled, r.veto_condition, r.veto_amount, r.status, r.remark, r.created_by,
                   DATE_FORMAT(r.created_at, '%Y-%m-%d %H:%i:%s') AS created_at,
                   DATE_FORMAT(r.updated_at, '%Y-%m-%d %H:%i:%s') AS updated_at,
                   m.metric_name, m.unit
            FROM acc_rule r
            JOIN acc_metric m ON m.metric_code = r.metric_code
            """;

    public List<Map<String, Object>> query(String metricCode, Integer status, boolean onlyEffective,
                                           String period) {
        StringBuilder sql = new StringBuilder(RULE_SELECT).append(" WHERE 1 = 1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (metricCode != null && !metricCode.isBlank()) {
            sql.append(" AND r.metric_code = :metricCode");
            params.addValue("metricCode", metricCode);
        }
        if (status != null) {
            sql.append(" AND r.status = :status");
            params.addValue("status", status);
        }
        if (onlyEffective) {
            sql.append(" AND r.status = 1 AND r.start_period <= :period AND (r.end_period IS NULL OR r.end_period >= :period)");
            params.addValue("period", period);
        }
        sql.append(" ORDER BY r.rule_code DESC, r.version DESC");
        List<Map<String, Object>> rules = jdbc.queryForList(sql.toString(), params);
        rules.forEach(this::attachTiers);
        return rules;
    }

    public Map<String, Object> findById(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(RULE_SELECT + " WHERE r.id = :id",
                new MapSqlParameterSource("id", id));
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> rule = rows.get(0);
        attachTiers(rule);
        return rule;
    }

    public Map<String, Object> findEffective(String metricCode, String period) {
        List<Map<String, Object>> rows = jdbc.queryForList(RULE_SELECT + """
                        WHERE r.metric_code = :metricCode AND r.status = 1
                          AND r.start_period <= :period AND (r.end_period IS NULL OR r.end_period >= :period)
                        ORDER BY r.version DESC LIMIT 1
                        """,
                new MapSqlParameterSource()
                        .addValue("metricCode", metricCode)
                        .addValue("period", period));
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> rule = rows.get(0);
        attachTiers(rule);
        return rule;
    }

    private void attachTiers(Map<String, Object> rule) {
        Long id = ((Number) rule.get("id")).longValue();
        List<Map<String, Object>> tiers = jdbc.queryForList("""
                SELECT id, rule_id, seq, lower_bound, upper_bound, rate, fixed_amount, formula
                FROM acc_rule_tier WHERE rule_id = :ruleId ORDER BY seq
                """, new MapSqlParameterSource("ruleId", id));
        rule.put("tiers", tiers);
        rule.put("veto_enabled", ((Number) rule.get("veto_enabled")).intValue());
        rule.put("status", ((Number) rule.get("status")).intValue());
        rule.put("version", ((Number) rule.get("version")).intValue());
    }

    public int nextVersion(String ruleCode) {
        Integer max = jdbc.queryForObject(
                "SELECT COALESCE(MAX(version), 0) FROM acc_rule WHERE rule_code = :code",
                new MapSqlParameterSource("code", ruleCode), Integer.class);
        return (max == null ? 0 : max) + 1;
    }

    public Long insert(Map<String, Object> r, List<Map<String, Object>> tiers) {
        String sql = """
                INSERT INTO acc_rule (rule_code, version, rule_name, metric_code, start_period, end_period,
                                      calc_mode, base_type, base_amount, tier_field, cap_amount, floor_amount,
                                      veto_enabled, veto_condition, veto_amount, status, remark, created_by)
                VALUES (:ruleCode, :version, :ruleName, :metricCode, :startPeriod, :endPeriod,
                        :calcMode, :baseType, :baseAmount, :tierField, :capAmount, :floorAmount,
                        :vetoEnabled, :vetoCondition, :vetoAmount, :status, :remark, :createdBy)
                """;
        MapSqlParameterSource params = new MapSqlParameterSource(r);
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update(sql, params, keyHolder, new String[]{"id"});
        Long id = keyHolder.getKey() == null ? null : keyHolder.getKey().longValue();
        replaceTiers(id, tiers);
        return id;
    }

    public void update(Long id, Map<String, Object> r, List<Map<String, Object>> tiers) {
        String sql = """
                UPDATE acc_rule SET rule_name = :ruleName, metric_code = :metricCode, start_period = :startPeriod,
                       end_period = :endPeriod, calc_mode = :calcMode, base_type = :baseType,
                       base_amount = :baseAmount, tier_field = :tierField, cap_amount = :capAmount,
                       floor_amount = :floorAmount, veto_enabled = :vetoEnabled, veto_condition = :vetoCondition,
                       veto_amount = :vetoAmount, status = :status, remark = :remark
                WHERE id = :id
                """;
        MapSqlParameterSource params = new MapSqlParameterSource(r).addValue("id", id);
        jdbc.update(sql, params);
        replaceTiers(id, tiers);
    }

    public void replaceTiers(Long ruleId, List<Map<String, Object>> tiers) {
        jdbc.update("DELETE FROM acc_rule_tier WHERE rule_id = :ruleId",
                new MapSqlParameterSource("ruleId", ruleId));
        if (tiers == null || tiers.isEmpty()) {
            return;
        }
        int seq = 1;
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> t : tiers) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("ruleId", ruleId);
            row.put("seq", seq++);
            row.put("lowerBound", t.get("lower_bound"));
            row.put("upperBound", t.get("upper_bound"));
            row.put("rate", t.get("rate"));
            row.put("fixedAmount", t.get("fixed_amount"));
            row.put("formula", t.get("formula"));
            rows.add(row);
        }
        jdbc.batchUpdate("""
                INSERT INTO acc_rule_tier (rule_id, seq, lower_bound, upper_bound, rate, fixed_amount, formula)
                VALUES (:ruleId, :seq, :lowerBound, :upperBound, :rate, :fixedAmount, :formula)
                """, rows.toArray(new MapSqlParameterSource[0]));
    }

    public void updateStatus(Long id, int status) {
        jdbc.update("UPDATE acc_rule SET status = :status, updated_at = NOW() WHERE id = :id",
                new MapSqlParameterSource().addValue("id", id).addValue("status", status));
    }

    public void delete(Long id) {
        jdbc.update("DELETE FROM acc_rule WHERE id = :id", new MapSqlParameterSource("id", id));
    }

    public int countResults(Long ruleId) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM acc_result WHERE rule_id = :id",
                new MapSqlParameterSource("id", ruleId), Integer.class);
        return n == null ? 0 : n;
    }
}

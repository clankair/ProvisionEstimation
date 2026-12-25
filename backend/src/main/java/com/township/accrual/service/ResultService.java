package com.township.accrual.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.township.accrual.common.BizException;
import com.township.accrual.common.Numbers;
import com.township.accrual.repository.BaseDataRepository;
import com.township.accrual.repository.ImportRepository;
import com.township.accrual.repository.ResultRepository;
import com.township.accrual.repository.RuleRepository;
import com.township.accrual.repository.ValueRepository;
import com.township.accrual.security.AuthContext;
import com.township.accrual.security.CurrentUser;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ResultService {

    private final ResultRepository resultRepository;
    private final RuleRepository ruleRepository;
    private final ValueRepository valueRepository;
    private final BaseDataRepository baseDataRepository;
    private final ImportRepository importRepository;
    private final CalcEngine calcEngine;
    private final LogService logService;
    private final ObjectMapper objectMapper;

    public ResultService(ResultRepository resultRepository, RuleRepository ruleRepository,
                         ValueRepository valueRepository, BaseDataRepository baseDataRepository,
                         ImportRepository importRepository, CalcEngine calcEngine,
                         LogService logService, ObjectMapper objectMapper) {
        this.resultRepository = resultRepository;
        this.ruleRepository = ruleRepository;
        this.valueRepository = valueRepository;
        this.baseDataRepository = baseDataRepository;
        this.importRepository = importRepository;
        this.calcEngine = calcEngine;
        this.logService = logService;
        this.objectMapper = objectMapper;
    }

    /* ------------------------------------------------------------------ */
    /* 测算                                                                */
    /* ------------------------------------------------------------------ */

    public Map<String, Object> recalculate(String period, Long branchId) {
        if (period == null || period.isBlank()) {
            throw new BizException("请选择考核期间");
        }
        if (baseDataRepository.findPeriod(period) == null) {
            throw new BizException("考核期间 " + period + " 未在系统中维护");
        }
        CurrentUser user = AuthContext.user();
        Long scopeBranch = user.isBranchUser() ? user.branchId() : branchId;

        List<Map<String, Object>> branches = baseDataRepository.listBranches(false);
        List<Map<String, Object>> metrics = baseDataRepository.listMetrics(true);
        String batchNo = "CALC" + period.replace("-", "")
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("HHmmss"));

        List<Map<String, Object>> skipped = new ArrayList<>();
        int computed = 0;
        BigDecimal total = BigDecimal.ZERO;

        for (Map<String, Object> branch : branches) {
            long bid = ((Number) branch.get("id")).longValue();
            if (scopeBranch != null && scopeBranch != bid) {
                continue;
            }
            if (((Number) branch.get("status")).intValue() != 1) {
                continue;
            }
            for (Map<String, Object> metric : metrics) {
                String metricCode = String.valueOf(metric.get("metric_code"));
                Map<String, Object> rule = ruleRepository.findEffective(metricCode, period);
                if (rule == null) {
                    skipped.add(skip(branch, metric, "无生效规则"));
                    continue;
                }
                Map<String, Object> target = valueRepository.findRaw(ValueRepository.Biz.TARGET, period, bid, metricCode);
                if (target == null) {
                    skipped.add(skip(branch, metric, "缺少目标值"));
                    continue;
                }
                Map<String, Object> actual = valueRepository.findRaw(ValueRepository.Biz.ACTUAL, period, bid, metricCode);
                if (actual == null) {
                    skipped.add(skip(branch, metric, "缺少完成值"));
                    continue;
                }
                BigDecimal targetValue = Numbers.toDecimal(target.get("value"));
                BigDecimal actualValue = Numbers.toDecimal(actual.get("value"));
                BigDecimal scale = baseDataRepository.unitScaleOf(metricCode);
                CalcEngine.CalcResult calc = calcEngine.calc(rule, targetValue, actualValue, scale);
                if (!calc.ok()) {
                    skipped.add(skip(branch, metric, calc.error()));
                    continue;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("period", period);
                row.put("branchId", bid);
                row.put("metricCode", metricCode);
                row.put("ruleId", rule.get("id"));
                row.put("ruleCode", rule.get("rule_code"));
                row.put("ruleVersion", rule.get("version"));
                row.put("targetValue", targetValue);
                row.put("actualValue", actualValue);
                row.put("completionRate", Numbers.round6(calc.completionRate()));
                row.put("baseAmount", calc.baseAmount());
                row.put("tierAmount", calc.tierAmount());
                row.put("capAmount", calc.capAmount());
                row.put("floorAmount", calc.floorAmount());
                row.put("vetoFlag", calc.vetoFlag() ? 1 : 0);
                row.put("finalAmount", calc.finalAmount());
                row.put("calcDetail", stepsJson(calc));
                row.put("batchNo", batchNo);
                row.put("calcBy", user.id());
                resultRepository.upsert(row);
                computed++;
                total = total.add(calc.finalAmount());
            }
        }

        logService.success("RESULT", "CALC", batchNo,
                "测算完成：生成 " + computed + " 条结果，跳过 " + skipped.size() + " 条，合计 "
                        + total.setScale(2, RoundingMode.HALF_UP) + " 元");

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("batchNo", batchNo);
        result.put("computed", computed);
        result.put("skipped", skipped);
        result.put("total", total.setScale(2, RoundingMode.HALF_UP));
        return result;
    }

    private Map<String, Object> skip(Map<String, Object> branch, Map<String, Object> metric, String reason) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("branch_name", branch.get("branch_name"));
        row.put("metric_name", metric.get("metric_name"));
        row.put("reason", reason);
        return row;
    }

    private String stepsJson(CalcEngine.CalcResult calc) {
        try {
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("steps", calc.steps());
            return objectMapper.writeValueAsString(detail);
        } catch (Exception e) {
            return "{\"steps\":[]}";
        }
    }

    /* ------------------------------------------------------------------ */
    /* 查询 / 导出                                                         */
    /* ------------------------------------------------------------------ */

    public List<Map<String, Object>> query(String period, Long branchId, String metricCode,
                                           String keyword, boolean vetoOnly) {
        CurrentUser user = AuthContext.user();
        Long scopeBranch = user.isBranchUser() ? user.branchId() : branchId;
        List<Map<String, Object>> rows = resultRepository.query(period, scopeBranch, metricCode, keyword, vetoOnly);
        rows.forEach(row -> {
            Object detail = row.get("calc_detail");
            if (detail != null) {
                try {
                    row.put("calc_detail", objectMapper.readValue(String.valueOf(detail),
                            new TypeReference<Map<String, Object>>() {
                            }));
                } catch (Exception e) {
                    row.put("calc_detail", Map.of("steps", List.of()));
                }
            }
            row.put("veto_flag", ((Number) row.get("veto_flag")).intValue());
        });
        return rows;
    }

    public String exportCsv(String period, Long branchId, String metricCode, boolean vetoOnly) {
        List<Map<String, Object>> rows = query(period, branchId, metricCode, null, vetoOnly);
        StringBuilder sb = new StringBuilder();
        sb.append("考核期间,单位编码,单位名称,指标编码,指标名称,目标值,完成值,完成率,规则编码,规则版本,"
                + "计基金额,档位金额,封顶金额,保底金额,是否否决,最终计提金额,计算批次号,计算时间\r\n");
        for (Map<String, Object> r : rows) {
            BigDecimal rate = Numbers.toDecimal(r.get("completion_rate"));
            sb.append(csv(r.get("period"))).append(',')
                    .append(csv(r.get("branch_code"))).append(',')
                    .append(csv(r.get("branch_name"))).append(',')
                    .append(csv(r.get("metric_code"))).append(',')
                    .append(csv(r.get("metric_name"))).append(',')
                    .append(csv(r.get("target_value"))).append(',')
                    .append(csv(r.get("actual_value"))).append(',')
                    .append(csv(rate == null ? "" : rate.multiply(BigDecimal.valueOf(100))
                            .setScale(2, RoundingMode.HALF_UP) + "%")).append(',')
                    .append(csv(r.get("rule_code"))).append(',')
                    .append(csv(r.get("rule_version"))).append(',')
                    .append(csv(r.get("base_amount"))).append(',')
                    .append(csv(r.get("tier_amount"))).append(',')
                    .append(csv(r.get("cap_amount"))).append(',')
                    .append(csv(r.get("floor_amount"))).append(',')
                    .append(csv(((Number) r.get("veto_flag")).intValue() == 1 ? "是" : "否")).append(',')
                    .append(csv(r.get("final_amount"))).append(',')
                    .append(csv(r.get("calc_batch_no"))).append(',')
                    .append(csv(r.get("calc_time"))).append("\r\n");
        }
        logService.success("RESULT", "EXPORT", period,
                "导出 " + rows.size() + " 条计提结果（期间 " + period + "）");
        return "\ufeff" + sb;
    }

    private String csv(Object v) {
        String s = v == null ? "" : String.valueOf(v);
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    /* ------------------------------------------------------------------ */
    /* 工作台统计                                                          */
    /* ------------------------------------------------------------------ */

    public Map<String, Object> dashboard(String period, Long branchId) {
        CurrentUser user = AuthContext.user();
        Long scopeBranch = user.isBranchUser() ? user.branchId() : branchId;
        if (period == null || period.isBlank()) {
            List<Map<String, Object>> periods = baseDataRepository.listPeriods();
            if (periods.isEmpty()) {
                throw new BizException("尚未维护考核期间");
            }
            period = String.valueOf(periods.get(0).get("period"));
        }
        List<Map<String, Object>> rows = resultRepository.query(period, scopeBranch, null, null, false);
        List<Map<String, Object>> branches = baseDataRepository.listBranches(false);

        BigDecimal totalAmount = BigDecimal.ZERO;
        BigDecimal rateSum = BigDecimal.ZERO;
        int rateCount = 0;
        int vetoCount = 0;
        java.util.Set<Long> qualified = new java.util.HashSet<>();
        int[] dist = new int[4];

        for (Map<String, Object> r : rows) {
            BigDecimal amount = Numbers.toDecimal(r.get("final_amount"));
            totalAmount = totalAmount.add(amount == null ? BigDecimal.ZERO : amount);
            BigDecimal rate = Numbers.toDecimal(r.get("completion_rate"));
            int veto = ((Number) r.get("veto_flag")).intValue();
            if (veto == 1) {
                vetoCount++;
            }
            if (rate != null) {
                rateSum = rateSum.add(rate);
                rateCount++;
                if (rate.compareTo(BigDecimal.ONE) >= 0) {
                    qualified.add(((Number) r.get("branch_id")).longValue());
                }
            }
            if (rate == null || veto == 1 || rate.compareTo(new BigDecimal("0.6")) < 0) {
                dist[3]++;
            } else if (rate.compareTo(BigDecimal.ONE) >= 0) {
                dist[0]++;
            } else if (rate.compareTo(new BigDecimal("0.8")) >= 0) {
                dist[1]++;
            } else {
                dist[2]++;
            }
        }

        List<Map<String, Object>> byBranch = new ArrayList<>();
        for (Map<String, Object> b : branches) {
            long bid = ((Number) b.get("id")).longValue();
            if (scopeBranch != null && scopeBranch != bid) {
                continue;
            }
            BigDecimal amount = BigDecimal.ZERO;
            BigDecimal sum = BigDecimal.ZERO;
            int count = 0;
            int rowCount = 0;
            for (Map<String, Object> r : rows) {
                if (((Number) r.get("branch_id")).longValue() != bid) {
                    continue;
                }
                amount = amount.add(Numbers.toDecimal(r.get("final_amount")) == null
                        ? BigDecimal.ZERO : Numbers.toDecimal(r.get("final_amount")));
                BigDecimal rate = Numbers.toDecimal(r.get("completion_rate"));
                if (rate != null) {
                    sum = sum.add(rate);
                    count++;
                }
                rowCount++;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("branch_id", bid);
            item.put("branch_name", b.get("branch_name"));
            item.put("amount", amount);
            item.put("avgRate", count == 0 ? null : sum.divide(BigDecimal.valueOf(count), 6, RoundingMode.HALF_UP));
            item.put("count", rowCount);
            byBranch.add(item);
        }
        byBranch.sort((a, b) -> ((BigDecimal) b.get("amount")).compareTo((BigDecimal) a.get("amount")));

        List<Map<String, Object>> trend = new ArrayList<>();
        for (Map<String, Object> t : resultRepository.trend(scopeBranch)) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("period", t.get("period"));
            item.put("amount", t.get("amount") == null ? BigDecimal.ZERO : t.get("amount"));
            trend.add(item);
        }

        List<Map<String, Object>> distList = new ArrayList<>();
        distList.add(distItem("达标（≥100%）", dist[0], "#12b3a6"));
        distList.add(distItem("接近达标（80%~100%）", dist[1], "#1f6feb"));
        distList.add(distItem("待提升（60%~80%）", dist[2], "#e6a23c"));
        distList.add(distItem("否决/低于60%", dist[3], "#f56c6c"));

        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalAmount", totalAmount);
        stats.put("avgRate", rateCount == 0 ? null
                : rateSum.divide(BigDecimal.valueOf(rateCount), 6, RoundingMode.HALF_UP));
        stats.put("qualifiedBranches", qualified.size());
        stats.put("branchCount", byBranch.size());
        stats.put("vetoCount", vetoCount);
        stats.put("resultCount", rows.size());
        stats.put("period", period);
        stats.put("trend", trend);
        stats.put("byBranch", byBranch);
        stats.put("dist", distList);
        stats.put("recentBatches", importRepository.recent(5));
        stats.put("recentLogs", logService.recent(6));
        return stats;
    }

    private Map<String, Object> distItem(String label, int count, String color) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("label", label);
        item.put("count", count);
        item.put("color", color);
        return item;
    }
}

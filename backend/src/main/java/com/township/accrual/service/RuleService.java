package com.township.accrual.service;

import com.township.accrual.common.BizException;
import com.township.accrual.common.Numbers;
import com.township.accrual.repository.BaseDataRepository;
import com.township.accrual.repository.RuleRepository;
import com.township.accrual.security.AuthContext;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class RuleService {

    private static final Set<String> CALC_MODES = Set.of("TIER", "RATE", "FIXED");
    private static final Set<String> BASE_TYPES = Set.of("TARGET", "ACTUAL", "FIXED");
    private static final Set<String> TIER_FIELDS = Set.of("RATE", "ACTUAL");

    private final RuleRepository ruleRepository;
    private final BaseDataRepository baseDataRepository;
    private final CalcEngine calcEngine;
    private final LogService logService;

    public RuleService(RuleRepository ruleRepository, BaseDataRepository baseDataRepository,
                       CalcEngine calcEngine, LogService logService) {
        this.ruleRepository = ruleRepository;
        this.baseDataRepository = baseDataRepository;
        this.calcEngine = calcEngine;
        this.logService = logService;
    }

    public List<Map<String, Object>> query(String metricCode, Integer status) {
        return ruleRepository.query(metricCode, status, false, null);
    }

    public Map<String, Object> get(Long id) {
        Map<String, Object> rule = ruleRepository.findById(id);
        if (rule == null) {
            throw BizException.notFound("规则版本不存在");
        }
        return rule;
    }

    public Map<String, Object> create(Map<String, Object> body) {
        Map<String, Object> rule = normalize(body, true);
        Long id = ruleRepository.insert(rule, tiers(body));
        logService.success("RULE", "CREATE", rule.get("ruleCode") + "-v" + rule.get("version"),
                "新增规则 " + rule.get("ruleName") + " v" + rule.get("version"));
        return get(id);
    }

    public Map<String, Object> update(Long id, Map<String, Object> body) {
        Map<String, Object> exist = ruleRepository.findById(id);
        if (exist == null) {
            throw BizException.notFound("规则版本不存在");
        }
        Map<String, Object> rule = normalize(body, false);
        ruleRepository.update(id, rule, tiers(body));
        logService.success("RULE", "UPDATE", exist.get("rule_code") + "-v" + exist.get("version"),
                "修改规则 " + rule.get("ruleName") + " v" + exist.get("version"));
        return get(id);
    }

    public void changeStatus(Long id, int status) {
        Map<String, Object> rule = ruleRepository.findById(id);
        if (rule == null) {
            throw BizException.notFound("规则版本不存在");
        }
        if (status != 0 && status != 1 && status != 2) {
            throw new BizException("状态值非法");
        }
        ruleRepository.updateStatus(id, status);
        logService.success("RULE", status == 1 ? "ENABLE" : "DISABLE",
                rule.get("rule_code") + "-v" + rule.get("version"),
                status == 1 ? "启用规则版本 v" + rule.get("version") : "停用规则版本 v" + rule.get("version"));
    }

    public Map<String, Object> newVersion(Long id) {
        Map<String, Object> rule = ruleRepository.findById(id);
        if (rule == null) {
            throw BizException.notFound("规则版本不存在");
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        copy.put("ruleCode", rule.get("rule_code"));
        copy.put("version", ruleRepository.nextVersion(String.valueOf(rule.get("rule_code"))));
        copy.put("ruleName", rule.get("rule_name"));
        copy.put("metricCode", rule.get("metric_code"));
        copy.put("startPeriod", rule.get("start_period"));
        copy.put("endPeriod", rule.get("end_period"));
        copy.put("calcMode", rule.get("calc_mode"));
        copy.put("baseType", rule.get("base_type"));
        copy.put("baseAmount", rule.get("base_amount"));
        copy.put("tierField", rule.get("tier_field"));
        copy.put("capAmount", rule.get("cap_amount"));
        copy.put("floorAmount", rule.get("floor_amount"));
        copy.put("vetoEnabled", rule.get("veto_enabled"));
        copy.put("vetoCondition", rule.get("veto_condition"));
        copy.put("vetoAmount", rule.get("veto_amount"));
        copy.put("status", 0);
        copy.put("remark", "基于 v" + rule.get("version") + " 升版");
        copy.put("createdBy", AuthContext.user().id());
        List<Map<String, Object>> tiers = new ArrayList<>();
        Object tierObj = rule.get("tiers");
        if (tierObj instanceof List<?> list) {
            for (Object o : list) {
                if (o instanceof Map<?, ?> t) {
                    Map<String, Object> tier = new LinkedHashMap<>();
                    tier.put("lower_bound", t.get("lower_bound"));
                    tier.put("upper_bound", t.get("upper_bound"));
                    tier.put("rate", t.get("rate"));
                    tier.put("fixed_amount", t.get("fixed_amount"));
                    tier.put("formula", t.get("formula"));
                    tiers.add(tier);
                }
            }
        }
        Long newId = ruleRepository.insert(copy, tiers);
        logService.success("RULE", "CREATE", copy.get("ruleCode") + "-v" + copy.get("version"),
                "基于 v" + rule.get("version") + " 生成新版本 v" + copy.get("version") + "（草稿）");
        return get(newId);
    }

    public void delete(Long id) {
        Map<String, Object> rule = ruleRepository.findById(id);
        if (rule == null) {
            return;
        }
        if (((Number) rule.get("status")).intValue() == 1) {
            throw new BizException("生效中的规则版本不允许删除，请先停用");
        }
        if (ruleRepository.countResults(id) > 0) {
            throw new BizException("该规则版本已被计提结果引用，不允许删除");
        }
        ruleRepository.delete(id);
        logService.success("RULE", "DELETE", rule.get("rule_code") + "-v" + rule.get("version"),
                "删除规则版本 v" + rule.get("version"));
    }

    public Map<String, Object> trial(Long ruleId, BigDecimal target, BigDecimal actual) {
        Map<String, Object> rule = get(ruleId);
        BigDecimal scale = baseDataRepository.unitScaleOf(String.valueOf(rule.get("metric_code")));
        CalcEngine.CalcResult result = calcEngine.calc(rule, target, actual, scale);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", result.ok());
        out.put("error", result.error());
        out.put("completionRate", result.completionRate());
        out.put("baseAmount", result.baseAmount());
        out.put("tierAmount", result.tierAmount());
        out.put("capAmount", result.capAmount());
        out.put("floorAmount", result.floorAmount());
        out.put("vetoFlag", result.vetoFlag() ? 1 : 0);
        out.put("finalAmount", result.finalAmount());
        out.put("steps", result.steps());
        return out;
    }

    private Map<String, Object> normalize(Map<String, Object> body, boolean creating) {
        String ruleCode = str(body.get("rule_code"));
        String ruleName = str(body.get("rule_name"));
        String metricCode = str(body.get("metric_code"));
        String startPeriod = str(body.get("start_period"));
        String endPeriod = str(body.get("end_period"));
        String calcMode = str(body.get("calc_mode"));
        String baseType = str(body.get("base_type"));
        String tierField = str(body.get("tier_field"));

        if (creating && (ruleCode == null || ruleCode.isBlank())) {
            throw new BizException("规则编码不能为空");
        }
        if (ruleName == null || ruleName.isBlank()) {
            throw new BizException("规则名称不能为空");
        }
        if (metricCode == null || baseDataRepository.findMetric(metricCode) == null) {
            throw new BizException("适用指标不存在");
        }
        if (startPeriod == null || !startPeriod.matches("^\\d{4}-(0[1-9]|1[0-2])$")) {
            throw new BizException("起始期间格式应为 yyyy-MM");
        }
        if (endPeriod != null && !endPeriod.isBlank()) {
            if (!endPeriod.matches("^\\d{4}-(0[1-9]|1[0-2])$")) {
                throw new BizException("结束期间格式应为 yyyy-MM");
            }
            if (endPeriod.compareTo(startPeriod) < 0) {
                throw new BizException("结束期间不能早于起始期间");
            }
        } else {
            endPeriod = null;
        }
        if (calcMode == null || !CALC_MODES.contains(calcMode)) {
            throw new BizException("计算方式非法，支持 TIER / RATE / FIXED");
        }
        if (baseType == null || !BASE_TYPES.contains(baseType)) {
            throw new BizException("计基类型非法，支持 TARGET / ACTUAL / FIXED");
        }
        if (tierField == null || tierField.isBlank()) {
            tierField = "RATE";
        }
        if (!TIER_FIELDS.contains(tierField)) {
            throw new BizException("阶梯分档依据非法，支持 RATE / ACTUAL");
        }
        BigDecimal baseAmount = Numbers.toDecimal(body.get("base_amount"));
        if ("FIXED".equals(baseType) && baseAmount == null) {
            throw new BizException("计基类型为固定金额时必须填写固定计基金额");
        }
        BigDecimal capAmount = Numbers.toDecimal(body.get("cap_amount"));
        BigDecimal floorAmount = Numbers.toDecimal(body.get("floor_amount"));
        if (capAmount != null && capAmount.compareTo(BigDecimal.ZERO) < 0) {
            throw new BizException("封顶金额不能为负数");
        }
        if (floorAmount != null && floorAmount.compareTo(BigDecimal.ZERO) < 0) {
            throw new BizException("保底金额不能为负数");
        }
        if (capAmount != null && floorAmount != null && floorAmount.compareTo(capAmount) > 0) {
            throw new BizException("保底金额不能大于封顶金额");
        }
        int vetoEnabled = boolInt(body.get("veto_enabled"));
        String vetoCondition = str(body.get("veto_condition"));
        if (vetoEnabled == 1) {
            if (vetoCondition == null || vetoCondition.isBlank()) {
                throw new BizException("启用否决项时必须填写否决条件");
            }
            if (!vetoCondition.matches("^\\s*(RATE|ACTUAL)\\s*(<=|>=|<|>)\\s*-?\\d+(\\.\\d+)?\\s*$")) {
                throw new BizException("否决条件格式非法，示例：RATE<0.6");
            }
        }
        BigDecimal vetoAmount = Numbers.toDecimal(body.get("veto_amount"));
        int status = body.get("status") == null ? 0 : ((Number) body.get("status")).intValue();
        if (status < 0 || status > 2) {
            throw new BizException("状态值非法");
        }

        Map<String, Object> rule = new LinkedHashMap<>();
        rule.put("ruleCode", ruleCode);
        rule.put("version", creating ? ruleRepository.nextVersion(ruleCode) : null);
        rule.put("ruleName", ruleName);
        rule.put("metricCode", metricCode);
        rule.put("startPeriod", startPeriod);
        rule.put("endPeriod", endPeriod);
        rule.put("calcMode", calcMode);
        rule.put("baseType", baseType);
        rule.put("baseAmount", "FIXED".equals(baseType) ? baseAmount : null);
        rule.put("tierField", tierField);
        rule.put("capAmount", capAmount);
        rule.put("floorAmount", floorAmount);
        rule.put("vetoEnabled", vetoEnabled);
        rule.put("vetoCondition", vetoEnabled == 1 ? vetoCondition.trim() : null);
        rule.put("vetoAmount", vetoAmount == null ? BigDecimal.ZERO : vetoAmount);
        rule.put("status", status);
        rule.put("remark", str(body.get("remark")));
        rule.put("createdBy", AuthContext.user() == null ? null : AuthContext.user().id());
        return rule;
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> tiers(Map<String, Object> body) {
        Object raw = body.get("tiers");
        List<Map<String, Object>> result = new ArrayList<>();
        if (!(raw instanceof List<?> list)) {
            return result;
        }
        int seq = 1;
        for (Object o : list) {
            if (!(o instanceof Map<?, ?> item)) {
                continue;
            }
            Map<String, Object> tier = new LinkedHashMap<>();
            BigDecimal lower = Numbers.toDecimal(item.get("lower_bound"));
            BigDecimal upper = Numbers.toDecimal(item.get("upper_bound"));
            BigDecimal rate = Numbers.toDecimal(item.get("rate"));
            BigDecimal fixed = Numbers.toDecimal(item.get("fixed_amount"));
            if (lower != null && upper != null && lower.compareTo(upper) >= 0) {
                throw new BizException("第 " + seq + " 档下限必须小于上限");
            }
            if (rate == null && fixed == null) {
                throw new BizException("第 " + seq + " 档需填写计提比例或固定金额");
            }
            if (rate != null && (rate.compareTo(BigDecimal.ZERO) < 0)) {
                throw new BizException("第 " + seq + " 档计提比例不能为负数");
            }
            tier.put("lower_bound", lower);
            tier.put("upper_bound", upper);
            tier.put("rate", rate);
            tier.put("fixed_amount", fixed);
            tier.put("formula", item.get("formula") == null ? null : String.valueOf(item.get("formula")));
            result.add(tier);
            seq++;
        }
        String calcMode = str(body.get("calc_mode"));
        if (result.isEmpty() && !"FIXED".equals(calcMode)) {
            throw new BizException("请至少配置一个阶梯档位");
        }
        return result;
    }

    private int boolInt(Object v) {
        if (v instanceof Boolean b) {
            return b ? 1 : 0;
        }
        if (v instanceof Number n) {
            return n.intValue() == 1 ? 1 : 0;
        }
        if (v == null) {
            return 0;
        }
        return "1".equals(String.valueOf(v)) || "true".equalsIgnoreCase(String.valueOf(v)) ? 1 : 0;
    }

    private String str(Object v) {
        return v == null ? null : String.valueOf(v).trim();
    }
}

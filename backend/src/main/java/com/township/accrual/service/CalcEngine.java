package com.township.accrual.service;

import com.township.accrual.common.Numbers;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 计提计算引擎：与 acc_rule / acc_rule_tier 配置一一对应。
 * calc_mode  TIER 阶梯 / RATE 比例 / FIXED 固定
 * base_type  TARGET 目标值 / ACTUAL 完成值 / FIXED 固定金额
 * tier_field RATE 完成率 / ACTUAL 完成值
 * 计算顺序：否决项 → 计基 → 命中档位/比例 → 封顶 → 保底。
 */
@Service
public class CalcEngine {

    private static final Pattern CONDITION =
            Pattern.compile("^\\s*(RATE|ACTUAL)\\s*(<=|>=|<|>)\\s*(-?\\d+(?:\\.\\d+)?)\\s*$");

    public record Step(String name, String detail) {
    }

    public record CalcResult(boolean ok, String error, BigDecimal completionRate, BigDecimal baseAmount,
                             BigDecimal tierAmount, BigDecimal capAmount, BigDecimal floorAmount,
                             boolean vetoFlag, BigDecimal finalAmount, List<Step> steps) {
    }

    public BigDecimal completionRate(BigDecimal target, BigDecimal actual) {
        if (target == null || target.compareTo(BigDecimal.ZERO) == 0) {
            return null;
        }
        BigDecimal a = actual == null ? BigDecimal.ZERO : actual;
        return a.divide(target, 8, RoundingMode.HALF_UP);
    }

    @SuppressWarnings("unchecked")
    public CalcResult calc(Map<String, Object> rule, BigDecimal targetValue, BigDecimal actualValue,
                           BigDecimal unitScale) {
        List<Step> steps = new ArrayList<>();
        BigDecimal target = targetValue == null ? BigDecimal.ZERO : targetValue;
        BigDecimal actual = actualValue == null ? BigDecimal.ZERO : actualValue;
        BigDecimal rate = completionRate(target, actual);
        BigDecimal scale = unitScale == null || unitScale.compareTo(BigDecimal.ZERO) == 0
                ? BigDecimal.ONE : unitScale;

        steps.add(new Step("数据准备", "目标值 " + plain(target) + "，完成值 " + plain(actual) + "，完成率 "
                + (rate == null ? "无法计算" : rate.multiply(BigDecimal.valueOf(100)).setScale(2, RoundingMode.HALF_UP) + "%")));

        if (rule == null) {
            return new CalcResult(false, "未找到匹配的生效规则", rate, BigDecimal.ZERO, BigDecimal.ZERO,
                    null, null, false, BigDecimal.ZERO, steps);
        }

        /* 1. 否决项 */
        int vetoEnabled = intOf(rule.get("veto_enabled"));
        if (vetoEnabled == 1) {
            String expr = rule.get("veto_condition") == null ? null : String.valueOf(rule.get("veto_condition"));
            Matcher m = expr == null ? null : CONDITION.matcher(expr);
            if (m != null && m.matches()) {
                String field = m.group(1);
                String op = m.group(2);
                BigDecimal limit = new BigDecimal(m.group(3));
                BigDecimal left = "RATE".equals(field) ? rate : actual;
                boolean hit = left != null && test(left, op, limit);
                steps.add(new Step("否决项校验", "条件 " + expr + "：" + (hit
                        ? "命中，计提金额置为否决金额" : "未命中，继续按档位计算")));
                if (hit) {
                    BigDecimal amount = Numbers.round2(decimalOf(rule.get("veto_amount"), BigDecimal.ZERO));
                    steps.add(new Step("结果", "触发否决项，最终计提金额 " + plain(amount) + " 元"));
                    return new CalcResult(true, null, rate, BigDecimal.ZERO, BigDecimal.ZERO, null, null,
                            true, amount, steps);
                }
            } else {
                steps.add(new Step("否决项校验", "条件表达式「" + expr + "」无法解析，已跳过"));
            }
        }

        /* 2. 计基 */
        String baseType = String.valueOf(rule.get("base_type"));
        BigDecimal baseAmount;
        if ("TARGET".equals(baseType)) {
            baseAmount = target.multiply(scale);
            steps.add(new Step("确定计基", "计基类型 = 目标值，计基金额 " + plain(baseAmount) + " 元"
                    + scaleHint(scale, target)));
        } else if ("ACTUAL".equals(baseType)) {
            baseAmount = actual.multiply(scale);
            steps.add(new Step("确定计基", "计基类型 = 完成值，计基金额 " + plain(baseAmount) + " 元"
                    + scaleHint(scale, actual)));
        } else {
            baseAmount = decimalOf(rule.get("base_amount"), BigDecimal.ZERO);
            steps.add(new Step("确定计基", "计基类型 = 固定金额，计基金额 " + plain(baseAmount) + " 元"));
        }

        /* 3. 命中档位 / 比例 */
        String calcMode = String.valueOf(rule.get("calc_mode"));
        String tierField = rule.get("tier_field") == null ? "RATE" : String.valueOf(rule.get("tier_field"));
        BigDecimal tierValue = "ACTUAL".equals(tierField) ? actual : rate;
        if ("RATE".equals(tierField) && rate == null) {
            return new CalcResult(false, "目标值为 0，无法计算完成率（阶梯依据为完成率）", rate,
                    Numbers.round2(baseAmount), BigDecimal.ZERO, null, null, false, BigDecimal.ZERO, steps);
        }

        BigDecimal raw;
        if ("FIXED".equals(calcMode)) {
            raw = decimalOf(rule.get("base_amount"), BigDecimal.ZERO);
            steps.add(new Step("固定计提", "计算方式 = 固定金额，计提 " + plain(raw)));
        } else {
            Map<String, Object> tier = resolveTier(castTiers(rule.get("tiers")), tierValue);
            if (tier == null) {
                return new CalcResult(false, "未命中任何阶梯档位，请检查档位上下限配置是否连续", rate,
                        Numbers.round2(baseAmount), BigDecimal.ZERO, null, null, false, BigDecimal.ZERO, steps);
            }
            String tierLabel = "第 " + intOf(tier.get("seq")) + " 档 " + tierText(tier);
            BigDecimal tierRate = Numbers.toDecimal(tier.get("rate"));
            if (tierRate != null) {
                raw = baseAmount.multiply(tierRate);
                steps.add(new Step("命中档位", tierFieldName(tierField) + " "
                        + tierValue.setScale(4, RoundingMode.HALF_UP) + " 命中 " + tierLabel
                        + "，比例 " + pct(tierRate)));
                steps.add(new Step("档位计算", plain(baseAmount) + " × " + pct(tierRate) + " = "
                        + raw.setScale(2, RoundingMode.HALF_UP)));
            } else {
                raw = decimalOf(tier.get("fixed_amount"), BigDecimal.ZERO);
                steps.add(new Step("命中档位", tierFieldName(tierField) + " "
                        + tierValue.setScale(4, RoundingMode.HALF_UP) + " 命中 " + tierLabel
                        + "，固定计提 " + plain(raw)));
            }
        }

        BigDecimal amount = raw;
        BigDecimal capAmount = null;
        BigDecimal floorAmount = null;

        /* 4. 封顶 / 保底 */
        BigDecimal cap = Numbers.toDecimal(rule.get("cap_amount"));
        if (cap != null) {
            if (amount.compareTo(cap) > 0) {
                amount = cap;
                capAmount = cap;
                steps.add(new Step("封顶校验", "原始金额 " + raw.setScale(2, RoundingMode.HALF_UP)
                        + " 超过封顶 " + plain(cap) + "，按封顶金额计提"));
            } else {
                steps.add(new Step("封顶校验", "封顶金额 " + plain(cap) + "，未触发"));
            }
        }
        BigDecimal floor = Numbers.toDecimal(rule.get("floor_amount"));
        if (floor != null) {
            if (amount.compareTo(floor) < 0) {
                amount = floor;
                floorAmount = floor;
                steps.add(new Step("保底校验", "金额低于保底 " + plain(floor) + "，按保底金额计提"));
            } else {
                steps.add(new Step("保底校验", "保底金额 " + plain(floor) + "，未触发"));
            }
        }

        BigDecimal finalAmount = Numbers.round2(amount);
        steps.add(new Step("结果", "最终计提金额 " + plain(finalAmount) + " 元"));
        return new CalcResult(true, null, rate, Numbers.round2(baseAmount), Numbers.round2(raw),
                capAmount, floorAmount, false, finalAmount, List.copyOf(steps));
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> castTiers(Object tiers) {
        if (tiers instanceof List<?> list) {
            return (List<Map<String, Object>>) list;
        }
        return List.of();
    }

    private Map<String, Object> resolveTier(List<Map<String, Object>> tiers, BigDecimal value) {
        List<Map<String, Object>> sorted = new ArrayList<>(tiers);
        sorted.sort(Comparator.comparingInt(t -> intOf(t.get("seq"))));
        for (Map<String, Object> tier : sorted) {
            BigDecimal lo = Numbers.toDecimal(tier.get("lower_bound"));
            BigDecimal up = Numbers.toDecimal(tier.get("upper_bound"));
            boolean okLo = lo == null || value.compareTo(lo) >= 0;
            boolean okUp = up == null || value.compareTo(up) < 0;
            if (okLo && okUp) {
                return tier;
            }
        }
        return null;
    }

    private boolean test(BigDecimal left, String op, BigDecimal right) {
        int c = left.compareTo(right);
        return switch (op) {
            case "<" -> c < 0;
            case "<=" -> c <= 0;
            case ">" -> c > 0;
            case ">=" -> c >= 0;
            default -> false;
        };
    }

    private String tierText(Map<String, Object> tier) {
        BigDecimal lo = Numbers.toDecimal(tier.get("lower_bound"));
        BigDecimal up = Numbers.toDecimal(tier.get("upper_bound"));
        return "[" + (lo == null ? "无下限" : plain(lo)) + ", " + (up == null ? "无上限" : plain(up)) + ")";
    }

    private String tierFieldName(String field) {
        return "ACTUAL".equals(field) ? "完成值" : "完成率";
    }

    private String pct(BigDecimal rate) {
        return rate.multiply(BigDecimal.valueOf(100)).setScale(3, RoundingMode.HALF_UP) + "%";
    }

    private String plain(BigDecimal v) {
        return v == null ? "-" : v.stripTrailingZeros().toPlainString();
    }

    private String scaleHint(BigDecimal scale, BigDecimal origin) {
        return scale.compareTo(BigDecimal.ONE) == 0 ? ""
                : "（原值 " + plain(origin) + " × 单位换算 " + plain(scale) + "）";
    }

    private BigDecimal decimalOf(Object v, BigDecimal def) {
        BigDecimal d = Numbers.toDecimal(v);
        return d == null ? def : d;
    }

    private int intOf(Object v) {
        if (v == null) {
            return 0;
        }
        if (v instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(v).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}

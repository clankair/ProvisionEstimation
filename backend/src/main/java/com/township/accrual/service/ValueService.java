package com.township.accrual.service;

import com.township.accrual.common.BizException;
import com.township.accrual.common.Numbers;
import com.township.accrual.repository.BaseDataRepository;
import com.township.accrual.repository.ValueRepository;
import com.township.accrual.security.AuthContext;
import com.township.accrual.security.CurrentUser;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@Service
public class ValueService {

    private final ValueRepository valueRepository;
    private final BaseDataRepository baseDataRepository;
    private final LogService logService;

    public ValueService(ValueRepository valueRepository, BaseDataRepository baseDataRepository,
                        LogService logService) {
        this.valueRepository = valueRepository;
        this.baseDataRepository = baseDataRepository;
        this.logService = logService;
    }

    public List<Map<String, Object>> query(ValueRepository.Biz biz, String period, Long branchId,
                                           String metricCode, String keyword, String dataSource) {
        return valueRepository.query(biz, period, scopeOf(branchId), metricCode, keyword, dataSource);
    }

    public Map<String, Object> save(ValueRepository.Biz biz, Map<String, Object> body) {
        CurrentUser user = AuthContext.user();
        String period = str(body.get("period"));
        if (period == null || !period.matches("^\\d{4}-(0[1-9]|1[0-2])$")) {
            throw new BizException("考核期间格式应为 yyyy-MM");
        }
        if (baseDataRepository.findPeriod(period) == null) {
            throw new BizException("考核期间 " + period + " 未在系统中维护");
        }
        Object branchRaw = body.get("branch_id");
        if (branchRaw == null) {
            throw new BizException("请选择单位");
        }
        Long branchId = ((Number) branchRaw).longValue();
        Map<String, Object> branch = baseDataRepository.findBranch(branchId);
        if (branch == null) {
            throw new BizException("单位不存在");
        }
        if ("CITY".equals(branch.get("branch_code"))) {
            throw new BizException("市公司本级不参与乡镇计提");
        }
        if (user.isBranchUser() && !branchId.equals(user.branchId())) {
            logService.denied(bizLabel(biz), "CREATE", String.valueOf(branch.get("branch_code")),
                    "分公司用户超出本单位数据范围");
            throw BizException.forbidden("分公司用户只能录入本单位数据");
        }
        String metricCode = str(body.get("metric_code"));
        Map<String, Object> metric = metricCode == null ? null : baseDataRepository.findMetric(metricCode);
        if (metric == null) {
            throw new BizException("指标编码 " + metricCode + " 不存在");
        }
        if (((Number) metric.get("status")).intValue() != 1) {
            throw new BizException("指标 " + metricCode + " 已停用");
        }
        BigDecimal value = Numbers.toDecimal(body.get("value") != null ? body.get("value") : body.get(
                biz == ValueRepository.Biz.TARGET ? "target_value" : "actual_value"));
        if (value == null) {
            throw new BizException("数值不能为空且必须为合法数字");
        }
        if (value.compareTo(BigDecimal.ZERO) < 0) {
            throw new BizException("数值不能为负数");
        }
        if (biz == ValueRepository.Biz.TARGET && value.compareTo(BigDecimal.ZERO) == 0) {
            throw new BizException("目标值为 0 将导致完成率无法计算，请填写大于 0 的数值");
        }
        String remark = str(body.get("remark"));
        valueRepository.upsert(biz, period, branchId, metricCode, value, "MANUAL", remark, null, user.id());
        logService.success(bizLabel(biz), "UPDATE", branch.get("branch_code") + "-" + period + "-" + metricCode,
                "手工录入" + biz.label + " " + value.toPlainString());
        return valueRepository.findOne(biz, period, branchId, metricCode);
    }

    public void delete(ValueRepository.Biz biz, Long id) {
        Map<String, Object> row = valueRepository.findById(biz, id);
        if (row == null) {
            throw BizException.notFound("记录不存在");
        }
        Long branchId = ((Number) row.get("branch_id")).longValue();
        CurrentUser user = AuthContext.user();
        if (user.isBranchUser() && !branchId.equals(user.branchId())) {
            logService.denied(bizLabel(biz), "DELETE", String.valueOf(id), "分公司用户超出本单位数据范围");
            throw BizException.forbidden("分公司用户只能操作本单位数据");
        }
        valueRepository.delete(biz, id);
        logService.success(bizLabel(biz), "DELETE", String.valueOf(id),
                "删除 " + row.get("branch_name") + " " + row.get("period") + " " + row.get("metric_name"));
    }

    private Long scopeOf(Long requested) {
        CurrentUser user = AuthContext.user();
        if (user != null && user.isBranchUser()) {
            return user.branchId();
        }
        return requested;
    }

    private String bizLabel(ValueRepository.Biz biz) {
        return biz == ValueRepository.Biz.TARGET ? "TARGET" : "ACTUAL";
    }

    private String str(Object v) {
        return v == null ? null : String.valueOf(v).trim();
    }
}

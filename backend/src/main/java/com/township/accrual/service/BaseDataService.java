package com.township.accrual.service;

import com.township.accrual.common.BizException;
import com.township.accrual.repository.BaseDataRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Service
public class BaseDataService {

    private static final Pattern PERIOD_PATTERN = Pattern.compile("^\\d{4}-(0[1-9]|1[0-2])$");

    private final BaseDataRepository baseDataRepository;
    private final LogService logService;

    public BaseDataService(BaseDataRepository baseDataRepository, LogService logService) {
        this.baseDataRepository = baseDataRepository;
        this.logService = logService;
    }

    /* ---------------- 单位 ---------------- */

    public List<Map<String, Object>> branches(boolean includeCity) {
        return baseDataRepository.listBranches(includeCity);
    }

    public Map<String, Object> saveBranch(Map<String, Object> body) {
        Long id = body.get("id") == null ? null : ((Number) body.get("id")).longValue();
        String name = str(body.get("branch_name"));
        String leader = str(body.get("leader_name"));
        int status = body.get("status") == null ? 1 : ((Number) body.get("status")).intValue();
        if (name == null || name.isBlank()) {
            throw new BizException("单位名称不能为空");
        }
        if (id == null) {
            String code = str(body.get("branch_code"));
            if (code == null || code.isBlank()) {
                throw new BizException("单位编码不能为空");
            }
            if (baseDataRepository.findBranchByCode(code) != null) {
                throw new BizException("单位编码 " + code + " 已存在");
            }
            baseDataRepository.insertBranch(code.trim(), name.trim(), "CITY", leader, status);
            id = baseDataRepository.branchIdByCode(code.trim());
            logService.success("USER", "CREATE", code, "新增单位 " + name);
        } else {
            Map<String, Object> exist = baseDataRepository.findBranch(id);
            if (exist == null) {
                throw BizException.notFound("单位不存在");
            }
            baseDataRepository.updateBranch(id, name.trim(), leader, status);
            logService.success("USER", "UPDATE", String.valueOf(exist.get("branch_code")), "修改单位 " + name);
        }
        return baseDataRepository.findBranch(id);
    }

    /* ---------------- 指标 ---------------- */

    public List<Map<String, Object>> metrics(boolean onlyEnabled) {
        return baseDataRepository.listMetrics(onlyEnabled);
    }

    public Map<String, Object> saveMetric(Map<String, Object> body) {
        String code = str(body.get("metric_code"));
        String name = str(body.get("metric_name"));
        if (code == null || code.isBlank()) {
            throw new BizException("指标编码不能为空");
        }
        if (name == null || name.isBlank()) {
            throw new BizException("指标名称不能为空");
        }
        String unit = str(body.get("unit"));
        int scale = body.get("value_scale") == null ? 2 : ((Number) body.get("value_scale")).intValue();
        if (scale < 0 || scale > 4) {
            throw new BizException("小数位需在 0~4 之间");
        }
        int status = body.get("status") == null ? 1 : ((Number) body.get("status")).intValue();
        String remark = str(body.get("remark"));
        Map<String, Object> exist = baseDataRepository.findMetric(code);
        if (exist == null) {
            baseDataRepository.insertMetric(code.trim(), name.trim(), unit, scale, status, remark);
            logService.success("USER", "CREATE", code, "新增指标 " + name);
        } else {
            baseDataRepository.updateMetric(code.trim(), name.trim(), unit, scale, status, remark);
            logService.success("USER", "UPDATE", code, "修改指标 " + name);
        }
        return baseDataRepository.findMetric(code);
    }

    /* ---------------- 期间 ---------------- */

    public List<Map<String, Object>> periods() {
        return baseDataRepository.listPeriods();
    }

    public Map<String, Object> savePeriod(Map<String, Object> body) {
        String period = str(body.get("period"));
        if (period == null || !PERIOD_PATTERN.matcher(period).matches()) {
            throw new BizException("期间格式应为 yyyy-MM，例如 2026-12");
        }
        String name = str(body.get("period_name"));
        String start = str(body.get("start_date"));
        String end = str(body.get("end_date"));
        try {
            YearMonth ym = YearMonth.parse(period);
            if (start == null || start.isBlank()) {
                start = ym.atDay(1).toString();
            }
            if (end == null || end.isBlank()) {
                end = ym.atEndOfMonth().toString();
            }
            LocalDate sd = LocalDate.parse(start);
            LocalDate ed = LocalDate.parse(end);
            if (ed.isBefore(sd)) {
                throw new BizException("结束日期不能早于开始日期");
            }
        } catch (DateTimeParseException e) {
            throw new BizException("日期格式非法，应为 yyyy-MM-dd");
        }
        if (name == null || name.isBlank()) {
            YearMonth ym = YearMonth.parse(period);
            name = ym.getYear() + "年" + ym.getMonthValue() + "月";
        }
        int status = body.get("status") == null ? 1 : ((Number) body.get("status")).intValue();
        Map<String, Object> exist = baseDataRepository.findPeriod(period);
        if (exist == null) {
            baseDataRepository.insertPeriod(period, name, start, end, status);
            logService.success("USER", "CREATE", period, "新增考核期间 " + name);
        } else {
            baseDataRepository.updatePeriod(period, name, start, end, status);
            logService.success("USER", "UPDATE", period, "修改考核期间 " + name);
        }
        return baseDataRepository.findPeriod(period);
    }

    /* ---------------- 用户与角色 ---------------- */

    private String str(Object v) {
        return v == null ? null : String.valueOf(v).trim();
    }
}

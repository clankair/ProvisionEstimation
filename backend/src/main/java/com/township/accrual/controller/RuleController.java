package com.township.accrual.controller;

import com.township.accrual.common.Numbers;
import com.township.accrual.service.RuleService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/rule")
public class RuleController {

    private final RuleService ruleService;

    public RuleController(RuleService ruleService) {
        this.ruleService = ruleService;
    }

    @GetMapping
    public List<Map<String, Object>> list(@RequestParam(required = false) String metricCode,
                                          @RequestParam(required = false) Integer status) {
        return ruleService.query(metricCode, status);
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable Long id) {
        return ruleService.get(id);
    }

    @PostMapping
    public Map<String, Object> create(@RequestBody Map<String, Object> body) {
        return ruleService.create(body);
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        return ruleService.update(id, body);
    }

    @PostMapping("/{id}/status")
    public Map<String, Object> changeStatus(@PathVariable Long id, @RequestParam int status) {
        ruleService.changeStatus(id, status);
        return Map.of("ok", true);
    }

    @PostMapping("/{id}/version")
    public Map<String, Object> newVersion(@PathVariable Long id) {
        return ruleService.newVersion(id);
    }

    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable Long id) {
        ruleService.delete(id);
        return Map.of("ok", true);
    }

    @PostMapping("/trial")
    public Map<String, Object> trial(@RequestBody Map<String, Object> body) {
        Long ruleId = body.get("ruleId") == null ? null : ((Number) body.get("ruleId")).longValue();
        BigDecimal target = Numbers.toDecimal(body.get("target"));
        BigDecimal actual = Numbers.toDecimal(body.get("actual"));
        return ruleService.trial(ruleId, target == null ? BigDecimal.ZERO : target,
                actual == null ? BigDecimal.ZERO : actual);
    }
}

package com.township.accrual.controller;

import com.township.accrual.repository.ValueRepository;
import com.township.accrual.service.ValueService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ValueController {

    private final ValueService valueService;

    public ValueController(ValueService valueService) {
        this.valueService = valueService;
    }

    /* ---------------- 目标值 ---------------- */

    @GetMapping("/target")
    public List<Map<String, Object>> listTargets(@RequestParam(required = false) String period,
                                                 @RequestParam(required = false) Long branchId,
                                                 @RequestParam(required = false) String metricCode,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) String dataSource) {
        return valueService.query(ValueRepository.Biz.TARGET, period, branchId, metricCode, keyword, dataSource);
    }

    @PostMapping("/target")
    public Map<String, Object> saveTarget(@RequestBody Map<String, Object> body) {
        return valueService.save(ValueRepository.Biz.TARGET, body);
    }

    @PutMapping("/target/{id}")
    public Map<String, Object> updateTarget(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        body.put("id", id);
        return valueService.save(ValueRepository.Biz.TARGET, body);
    }

    @DeleteMapping("/target/{id}")
    public Map<String, Object> deleteTarget(@PathVariable Long id) {
        valueService.delete(ValueRepository.Biz.TARGET, id);
        return Map.of("ok", true);
    }

    /* ---------------- 完成值 ---------------- */

    @GetMapping("/actual")
    public List<Map<String, Object>> listActuals(@RequestParam(required = false) String period,
                                                 @RequestParam(required = false) Long branchId,
                                                 @RequestParam(required = false) String metricCode,
                                                 @RequestParam(required = false) String keyword,
                                                 @RequestParam(required = false) String dataSource) {
        return valueService.query(ValueRepository.Biz.ACTUAL, period, branchId, metricCode, keyword, dataSource);
    }

    @PostMapping("/actual")
    public Map<String, Object> saveActual(@RequestBody Map<String, Object> body) {
        return valueService.save(ValueRepository.Biz.ACTUAL, body);
    }

    @PutMapping("/actual/{id}")
    public Map<String, Object> updateActual(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        body.put("id", id);
        return valueService.save(ValueRepository.Biz.ACTUAL, body);
    }

    @DeleteMapping("/actual/{id}")
    public Map<String, Object> deleteActual(@PathVariable Long id) {
        valueService.delete(ValueRepository.Biz.ACTUAL, id);
        return Map.of("ok", true);
    }
}

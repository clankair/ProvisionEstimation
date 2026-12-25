package com.township.accrual.controller;

import com.township.accrual.service.BaseDataService;
import com.township.accrual.service.LogService;
import com.township.accrual.service.UserService;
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
public class BaseDataController {

    private final BaseDataService baseDataService;
    private final UserService userService;
    private final LogService logService;

    public BaseDataController(BaseDataService baseDataService, UserService userService, LogService logService) {
        this.baseDataService = baseDataService;
        this.userService = userService;
        this.logService = logService;
    }

    /* ---------------- 单位 ---------------- */

    @GetMapping("/branch")
    public List<Map<String, Object>> branches(@RequestParam(defaultValue = "false") boolean includeCity) {
        return baseDataService.branches(includeCity);
    }

    @PostMapping("/branch")
    public Map<String, Object> createBranch(@RequestBody Map<String, Object> body) {
        return baseDataService.saveBranch(body);
    }

    @PutMapping("/branch/{id}")
    public Map<String, Object> updateBranch(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        body.put("id", id);
        return baseDataService.saveBranch(body);
    }

    /* ---------------- 指标 ---------------- */

    @GetMapping("/metric")
    public List<Map<String, Object>> metrics(@RequestParam(value = "all", defaultValue = "false") boolean all) {
        return baseDataService.metrics(!all);
    }

    @PostMapping("/metric")
    public Map<String, Object> createMetric(@RequestBody Map<String, Object> body) {
        return baseDataService.saveMetric(body);
    }

    @PutMapping("/metric/{code}")
    public Map<String, Object> updateMetric(@PathVariable String code, @RequestBody Map<String, Object> body) {
        body.put("metric_code", code);
        return baseDataService.saveMetric(body);
    }

    /* ---------------- 考核期间 ---------------- */

    @GetMapping("/period")
    public List<Map<String, Object>> periods() {
        return baseDataService.periods();
    }

    @PostMapping("/period")
    public Map<String, Object> createPeriod(@RequestBody Map<String, Object> body) {
        return baseDataService.savePeriod(body);
    }

    @PutMapping("/period/{period}")
    public Map<String, Object> updatePeriod(@PathVariable String period, @RequestBody Map<String, Object> body) {
        body.put("period", period);
        return baseDataService.savePeriod(body);
    }

    /* ---------------- 角色与用户 ---------------- */

    @GetMapping("/role")
    public List<Map<String, Object>> roles() {
        return userService.listRoles();
    }

    @GetMapping("/user")
    public List<Map<String, Object>> users() {
        return userService.list();
    }

    @PostMapping("/user")
    public Map<String, Object> createUser(@RequestBody Map<String, Object> body) {
        return userService.save(body);
    }

    @PutMapping("/user/{id}")
    public Map<String, Object> updateUser(@PathVariable Long id, @RequestBody Map<String, Object> body) {
        body.put("id", id);
        return userService.save(body);
    }

    /* ---------------- 操作日志 ---------------- */

    @GetMapping("/log")
    public List<Map<String, Object>> logs(@RequestParam(required = false) String module,
                                          @RequestParam(required = false) String action,
                                          @RequestParam(required = false) String keyword) {
        return logService.query(module, action, keyword);
    }
}

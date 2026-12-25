package com.township.accrual.controller;

import com.township.accrual.service.ResultService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class ResultController {

    private final ResultService resultService;

    public ResultController(ResultService resultService) {
        this.resultService = resultService;
    }

    @PostMapping("/result/recalc")
    public Map<String, Object> recalc(@RequestBody Map<String, Object> body) {
        String period = body.get("period") == null ? null : String.valueOf(body.get("period"));
        Long branchId = body.get("branchId") == null || String.valueOf(body.get("branchId")).isBlank()
                ? null : ((Number) body.get("branchId")).longValue();
        return resultService.recalculate(period, branchId);
    }

    @GetMapping("/result")
    public List<Map<String, Object>> results(@RequestParam(required = false) String period,
                                             @RequestParam(required = false) Long branchId,
                                             @RequestParam(required = false) String metricCode,
                                             @RequestParam(required = false) String keyword,
                                             @RequestParam(defaultValue = "false") boolean vetoOnly) {
        return resultService.query(period, branchId, metricCode, keyword, vetoOnly);
    }

    @GetMapping("/result/export")
    public ResponseEntity<String> export(@RequestParam String period,
                                         @RequestParam(required = false) Long branchId,
                                         @RequestParam(required = false) String metricCode,
                                         @RequestParam(defaultValue = "false") boolean vetoOnly) {
        String csv = resultService.exportCsv(period, branchId, metricCode, vetoOnly);
        String fileName = "计提结果-" + period + "-" + LocalDate.now() + ".csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=" + java.net.URLEncoder.encode(fileName, StandardCharsets.UTF_8))
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv);
    }

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard(@RequestParam(required = false) String period,
                                         @RequestParam(required = false) Long branchId) {
        return resultService.dashboard(period, branchId);
    }
}

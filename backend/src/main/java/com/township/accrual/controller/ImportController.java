package com.township.accrual.controller;

import com.township.accrual.service.ImportService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/import")
public class ImportController {

    private final ImportService importService;

    public ImportController(ImportService importService) {
        this.importService = importService;
    }

    /** 拖入文件解析 + 字段映射 + 逐行校验预览（不落业务数据，仅保存草稿批次） */
    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> preview(@RequestPart("file") MultipartFile file,
                                       @RequestParam String bizType,
                                       @RequestParam String period,
                                       @RequestParam(required = false) Long branchId) {
        return importService.preview(file, bizType, period, branchId);
    }

    /** 确认导入：有效行入库并自动触发该期间测算 */
    @PostMapping("/commit")
    public Map<String, Object> commit(@RequestBody Map<String, Object> body) {
        Long batchId = body.get("batchId") == null ? null : ((Number) body.get("batchId")).longValue();
        return importService.commit(batchId);
    }

    @GetMapping("/batch")
    public List<Map<String, Object>> batches(@RequestParam(required = false) String bizType,
                                              @RequestParam(required = false) String period,
                                              @RequestParam(required = false) String keyword) {
        return importService.queryBatches(bizType, period, keyword);
    }

    @GetMapping("/batch/{id}/detail")
    public List<Map<String, Object>> details(@PathVariable Long id) {
        return importService.details(id);
    }

    /** 下载导入模板（含脱敏样例行） */
    @GetMapping("/template")
    public ResponseEntity<String> template(@RequestParam String bizType,
                                           @RequestParam String period,
                                           @RequestParam(required = false) Long branchId) {
        String csv = importService.templateCsv(bizType, period, branchId);
        String fileName = ("TARGET".equalsIgnoreCase(bizType) ? "目标" : "完成值") + "导入模板-" + period + ".csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=" + java.net.URLEncoder.encode(fileName, StandardCharsets.UTF_8))
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv);
    }
}

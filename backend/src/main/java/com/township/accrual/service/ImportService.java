package com.township.accrual.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.township.accrual.common.BizException;
import com.township.accrual.common.Numbers;
import com.township.accrual.repository.BaseDataRepository;
import com.township.accrual.repository.ImportRepository;
import com.township.accrual.repository.ValueRepository;
import com.township.accrual.security.AuthContext;
import com.township.accrual.security.CurrentUser;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 拖入导入：解析 Excel / CSV → 表头字段映射 → 逐行校验 → 预览 → 入库 → 自动测算。
 */
@Service
public class ImportService {

    private static final Map<String, String> FIELD_LABEL = Map.of(
            "branchCode", "单位编码",
            "branchName", "单位名称",
            "metricCode", "指标编码",
            "metricName", "指标名称",
            "period", "期间",
            "targetValue", "目标值",
            "actualValue", "完成值");

    private static final int MAX_ROWS = 5000;

    private final ImportRepository importRepository;
    private final BaseDataRepository baseDataRepository;
    private final ValueRepository valueRepository;
    private final ResultService resultService;
    private final LogService logService;
    private final ObjectMapper objectMapper;

    public ImportService(ImportRepository importRepository, BaseDataRepository baseDataRepository,
                         ValueRepository valueRepository, ResultService resultService,
                         LogService logService, ObjectMapper objectMapper) {
        this.importRepository = importRepository;
        this.baseDataRepository = baseDataRepository;
        this.valueRepository = valueRepository;
        this.resultService = resultService;
        this.logService = logService;
        this.objectMapper = objectMapper;
    }

    /* ------------------------------------------------------------------ */
    /* 预览                                                                */
    /* ------------------------------------------------------------------ */

    public Map<String, Object> preview(MultipartFile file, String bizType, String period, Long branchId) {
        String biz = normalizeBiz(bizType);
        CurrentUser user = AuthContext.user();
        if (user.isBranchUser()) {
            if (!"TARGET".equals(biz)) {
                throw BizException.forbidden("分公司用户只能导入本单位目标值，完成值由市公司管理员统一导入");
            }
            branchId = user.branchId();
        }
        if (period == null || !period.matches("^\\d{4}-(0[1-9]|1[0-2])$")) {
            throw new BizException("导入期间格式应为 yyyy-MM");
        }
        if (baseDataRepository.findPeriod(period) == null) {
            throw new BizException("导入期间 " + period + " 未在系统中维护");
        }
        if (file == null || file.isEmpty()) {
            throw new BizException("文件为空，请检查后重新上传");
        }
        if (file.getSize() > 5L * 1024 * 1024) {
            throw new BizException("文件超过 5MB，请拆分后导入");
        }
        String fileName = file.getOriginalFilename() == null ? "未命名文件" : file.getOriginalFilename();
        String ext = extensionOf(fileName);
        if (!Set.of("xlsx", "xls", "csv").contains(ext)) {
            throw new BizException("文件格式不支持，仅支持 .xlsx / .xls / .csv");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new BizException("文件读取失败：" + e.getMessage());
        }
        String hash = sha256(bytes);
        Map<String, Object> duplicate = importRepository.findByHash(hash);

        ParsedFile parsed = parse(bytes, ext);
        if (parsed.headers.isEmpty()) {
            throw new BizException("未识别到表头，请检查第一行");
        }
        if (parsed.rows.isEmpty()) {
            throw new BizException("文件中没有数据行");
        }
        if (parsed.rows.size() > MAX_ROWS) {
            throw new BizException("单次导入不能超过 " + MAX_ROWS + " 行，请拆分后导入");
        }

        String valueField = "TARGET".equals(biz) ? "targetValue" : "actualValue";
        Map<String, String> mappingConfig = new HashMap<>();
        for (Map<String, Object> m : importRepository.mappings(biz)) {
            mappingConfig.put(clean(String.valueOf(m.get("source_header"))), String.valueOf(m.get("field_code")));
        }

        List<Map<String, Object>> mapping = new ArrayList<>();
        Set<String> fields = new HashSet<>();
        List<String> unknownHeaders = new ArrayList<>();
        for (String header : parsed.headers) {
            String field = mappingConfig.get(clean(header));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("header", header);
            item.put("field", field);
            item.put("label", field == null ? null : FIELD_LABEL.getOrDefault(field, field));
            mapping.add(item);
            if (field == null) {
                unknownHeaders.add(header);
            } else {
                fields.add(field);
            }
        }

        List<String> missing = new ArrayList<>();
        if (!fields.contains("branchCode") && !fields.contains("branchName")) {
            missing.add("单位编码 / 单位名称");
        }
        if (!fields.contains("metricCode") && !fields.contains("metricName")) {
            missing.add("指标编码 / 指标名称");
        }
        if (!fields.contains(valueField)) {
            missing.add(FIELD_LABEL.get(valueField));
        }

        Map<String, Integer> seen = new HashMap<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        int rowNo = 0;
        for (Map<String, String> raw : parsed.rows) {
            rowNo++;
            Map<String, String> data = new LinkedHashMap<>();
            for (Map<String, Object> m : mapping) {
                String field = (String) m.get("field");
                if (field == null) {
                    continue;
                }
                data.put(field, trimToNull(raw.get((String) m.get("header"))));
            }
            List<String> errors = new ArrayList<>();
            Map<String, Object> branch = resolveBranch(data.get("branchCode"), data.get("branchName"));
            Map<String, Object> metric = resolveMetric(data.get("metricCode"), data.get("metricName"));
            String rawValue = data.get(valueField);
            String rowPeriod = data.get("period") == null ? period : data.get("period").trim();

            if (branch == null) {
                errors.add("单位编码/名称不存在");
            } else if ("CITY".equals(branch.get("branch_code"))) {
                errors.add("市公司本级不参与乡镇计提");
            }
            if (metric == null) {
                errors.add("指标编码/名称不存在");
            }
            if (rawValue == null || rawValue.isBlank()) {
                errors.add("数值为空");
            } else {
                BigDecimal v = Numbers.toDecimal(rawValue);
                if (v == null) {
                    errors.add("数值非法");
                } else if (v.compareTo(BigDecimal.ZERO) < 0) {
                    errors.add("数值不能为负数");
                } else if ("TARGET".equals(biz) && v.compareTo(BigDecimal.ZERO) == 0) {
                    errors.add("目标值为 0，无法计算完成率");
                }
            }
            if (!rowPeriod.matches("^\\d{4}-(0[1-9]|1[0-2])$")) {
                errors.add("期间格式应为 yyyy-MM");
            } else if (baseDataRepository.findPeriod(rowPeriod) == null) {
                errors.add("期间 " + rowPeriod + " 未在系统中维护");
            }
            if (branchId != null && branch != null
                    && ((Number) branch.get("id")).longValue() != branchId) {
                errors.add("超出本单位数据范围");
            }
            if (branch != null && metric != null) {
                String key = branch.get("id") + "-" + metric.get("metric_code") + "-" + rowPeriod;
                Integer first = seen.get(key);
                if (first != null) {
                    errors.add("与第 " + first + " 行数据重复");
                } else {
                    seen.put(key, rowNo);
                }
            }
            BigDecimal value = Numbers.toDecimal(rawValue);

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("rowNo", rowNo);
            row.put("branch_id", branch == null ? null : branch.get("id"));
            row.put("branch_code", branch == null ? safe(data.get("branchCode")) : branch.get("branch_code"));
            row.put("branch_name", branch == null ? safe(data.get("branchName")) : branch.get("branch_name"));
            row.put("metric_code", metric == null ? safe(data.get("metricCode")) : metric.get("metric_code"));
            row.put("metric_name", metric == null ? safe(data.get("metricName")) : metric.get("metric_name"));
            row.put("period", rowPeriod);
            row.put("value", value == null ? null : value.stripTrailingZeros());
            row.put("valid", errors.isEmpty());
            row.put("error", String.join("；", errors));
            rows.add(row);
        }

        int successRows = (int) rows.stream().filter(r -> Boolean.TRUE.equals(r.get("valid"))).count();
        int failRows = rows.size() - successRows;
        boolean canCommit = missing.isEmpty() && successRows > 0 && duplicate == null;

        Map<String, Object> preview = new LinkedHashMap<>();
        preview.put("bizType", biz);
        preview.put("fileName", fileName);
        preview.put("fileSize", file.getSize());
        preview.put("fileHash", hash);
        preview.put("period", period);
        preview.put("headers", parsed.headers);
        preview.put("mapping", mapping);
        preview.put("unknownHeaders", unknownHeaders);
        preview.put("missing", missing);
        preview.put("rows", rows);
        preview.put("totalRows", rows.size());
        preview.put("successRows", successRows);
        preview.put("failRows", failRows);
        preview.put("duplicate", duplicate);
        preview.put("canCommit", canCommit);
        preview.put("batchId", null);

        if (canCommit) {
            Long batchId = saveDraft(biz, period, branchId, fileName, file.getSize(), hash, rows);
            preview.put("batchId", batchId);
        }
        return preview;
    }

    private Long saveDraft(String biz, String period, Long branchId, String fileName, long fileSize,
                           String hash, List<Map<String, Object>> rows) {
        CurrentUser user = AuthContext.user();
        String dayPrefix = "IMP" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE);
        Map<String, Object> batch = new LinkedHashMap<>();
        batch.put("batchNo", importRepository.nextBatchNo(dayPrefix));
        batch.put("bizType", biz);
        batch.put("period", period);
        batch.put("branchId", "BRANCH_USER".equals(user.roleCode()) ? user.branchId() : null);
        batch.put("fileName", fileName);
        batch.put("fileSize", fileSize);
        batch.put("fileHash", hash);
        batch.put("totalRows", rows.size());
        batch.put("successRows", rows.stream().filter(r -> Boolean.TRUE.equals(r.get("valid"))).count());
        batch.put("failRows", rows.stream().filter(r -> !Boolean.TRUE.equals(r.get("valid"))).count());
        batch.put("status", 0);
        batch.put("errorMsg", null);
        batch.put("uploaderId", user.id());
        Long batchId = importRepository.insertBatch(batch);
        insertDetails(batchId, rows);
        return batchId;
    }

    private void insertDetails(Long batchId, List<Map<String, Object>> rows) {
        importRepository.deleteDetails(batchId);
        List<Map<String, Object>> details = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("branchCode", r.get("branch_code"));
            data.put("branchName", r.get("branch_name"));
            data.put("metricCode", r.get("metric_code"));
            data.put("metricName", r.get("metric_name"));
            data.put("period", r.get("period"));
            data.put("value", r.get("value"));
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("batchId", batchId);
            detail.put("rowNo", r.get("rowNo"));
            detail.put("rowData", writeJson(data));
            detail.put("validFlag", Boolean.TRUE.equals(r.get("valid")) ? 1 : 0);
            detail.put("errorMsg", r.get("error") == null || String.valueOf(r.get("error")).isBlank()
                    ? null : truncate(String.valueOf(r.get("error")), 250));
            details.add(detail);
        }
        importRepository.insertDetails(details);
    }

    /* ------------------------------------------------------------------ */
    /* 提交入库 + 自动测算                                                 */
    /* ------------------------------------------------------------------ */

    public Map<String, Object> commit(Long batchId) {
        Map<String, Object> batch = importRepository.findBatch(batchId);
        if (batch == null) {
            throw BizException.notFound("导入批次不存在或已失效，请重新选择文件");
        }
        CurrentUser user = AuthContext.user();
        if (user.isBranchUser()) {
            Long batchBranch = batch.get("branch_id") == null ? null : ((Number) batch.get("branch_id")).longValue();
            Long uploader = batch.get("uploader_id") == null ? null : ((Number) batch.get("uploader_id")).longValue();
            if ((batchBranch != null && !batchBranch.equals(user.branchId())) && !user.id().equals(uploader)) {
                logService.denied("IMPORT", "IMPORT", String.valueOf(batch.get("batch_no")), "跨单位提交导入批次");
                throw BizException.forbidden("无权提交其他单位的导入批次");
            }
        }
        int status = ((Number) batch.get("status")).intValue();
        if (status != 0) {
            throw new BizException("该批次已提交（状态：" + status + "），请勿重复提交");
        }
        String hash = batch.get("file_hash") == null ? null : String.valueOf(batch.get("file_hash"));
        if (hash != null) {
            Map<String, Object> dup = importRepository.findByHash(hash);
            if (dup != null && !((Number) dup.get("id")).equals(batchId)) {
                throw new BizException("该文件已于 " + dup.get("created_at") + " 导入（批次号 "
                        + dup.get("batch_no") + "），请勿重复导入");
            }
        }

        List<Map<String, Object>> details = importRepository.listDetails(batchId);
        List<Map<String, Object>> validDetails = new ArrayList<>();
        List<Integer> invalidRows = new ArrayList<>();
        for (Map<String, Object> d : details) {
            if (((Number) d.get("valid_flag")).intValue() == 1) {
                validDetails.add(d);
            } else {
                invalidRows.add(((Number) d.get("row_no")).intValue());
            }
        }
        if (validDetails.isEmpty()) {
            importRepository.markCommitted(batchId, 4, "没有校验通过的数据行，导入失败");
            throw new BizException("没有校验通过的数据行，无法导入");
        }

        ValueRepository.Biz biz = "TARGET".equals(batch.get("biz_type"))
                ? ValueRepository.Biz.TARGET : ValueRepository.Biz.ACTUAL;
        Set<String> periods = new HashSet<>();
        for (Map<String, Object> d : validDetails) {
            Map<String, Object> data = readJson(String.valueOf(d.get("row_data")));
            Long branchId = baseDataRepository.branchIdByCode(String.valueOf(data.get("branchCode")));
            if (branchId == null) {
                continue;
            }
            String metricCode = data.get("metricCode") == null ? null : String.valueOf(data.get("metricCode"));
            String period = String.valueOf(data.get("period"));
            BigDecimal value = Numbers.toDecimal(data.get("value"));
            if (metricCode == null || value == null) {
                continue;
            }
            valueRepository.upsert(biz, period, branchId, metricCode, value, "EXCEL", null, batchId, user.id());
            periods.add(period);
        }

        String errorMsg = invalidRows.isEmpty() ? null
                : "第 " + invalidRows.toString().replace("[", "").replace("]", "") + " 行校验未通过";
        importRepository.markCommitted(batchId, invalidRows.isEmpty() ? 2 : 3, errorMsg);

        logService.success("IMPORT", "IMPORT", String.valueOf(batch.get("batch_no")),
                "导入 " + batch.get("file_name") + "，共 " + batch.get("total_rows") + " 行，成功 "
                        + validDetails.size() + " 行，失败 " + invalidRows.size() + " 行");

        List<Map<String, Object>> summaries = new ArrayList<>();
        for (String period : periods) {
            summaries.add(resultService.recalculate(period, null));
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("batchId", batchId);
        result.put("batchNo", batch.get("batch_no"));
        result.put("summary", summaries.isEmpty() ? null : summaries.get(0));
        result.put("summaries", summaries);
        return result;
    }

    /* ------------------------------------------------------------------ */
    /* 批次查询 / 模板                                                     */
    /* ------------------------------------------------------------------ */

    public List<Map<String, Object>> queryBatches(String bizType, String period, String keyword) {
        CurrentUser user = AuthContext.user();
        List<Map<String, Object>> rows = importRepository.query(bizType, period, keyword, null, null);
        if (user.isBranchUser()) {
            // 本单位批次 或 本人上传的批次
            rows.removeIf(r -> {
                Long bid = r.get("branch_id") == null ? null : ((Number) r.get("branch_id")).longValue();
                Long uid = r.get("uploader_id") == null ? null : ((Number) r.get("uploader_id")).longValue();
                return !user.branchId().equals(bid) && !user.id().equals(uid);
            });
        }
        rows.forEach(r -> {
            r.put("status", ((Number) r.get("status")).intValue());
            r.put("file_size", ((Number) r.get("file_size")).longValue());
        });
        return rows;
    }

    public List<Map<String, Object>> details(Long batchId) {
        Map<String, Object> batch = importRepository.findBatch(batchId);
        if (batch == null) {
            throw BizException.notFound("批次不存在");
        }
        CurrentUser user = AuthContext.user();
        if (user.isBranchUser()) {
            Long bid = batch.get("branch_id") == null ? null : ((Number) batch.get("branch_id")).longValue();
            Long uid = batch.get("uploader_id") == null ? null : ((Number) batch.get("uploader_id")).longValue();
            if (!user.branchId().equals(bid) && !user.id().equals(uid)) {
                throw BizException.forbidden("无权查看其他单位的导入批次");
            }
        }
        List<Map<String, Object>> rows = importRepository.listDetails(batchId);
        rows.forEach(r -> r.put("valid_flag", ((Number) r.get("valid_flag")).intValue()));
        return rows;
    }

    public String templateCsv(String bizType, String period, Long branchId) {
        String biz = normalizeBiz(bizType);
        CurrentUser user = AuthContext.user();
        if (user.isBranchUser()) {
            branchId = user.branchId();
        }
        boolean target = "TARGET".equals(biz);
        StringBuilder sb = new StringBuilder("\ufeff单位编码,单位名称,指标编码,指标名称,期间,")
                .append(target ? "目标值" : "完成值").append("\r\n");
        List<Map<String, Object>> branches = baseDataRepository.listBranches(false);
        List<Map<String, Object>> metrics = baseDataRepository.listMetrics(true);
        int branchLimit = branchId == null ? 3 : 12;
        int branchCount = 0;
        for (Map<String, Object> b : branches) {
            long bid = ((Number) b.get("id")).longValue();
            if (branchId != null && bid != branchId) {
                continue;
            }
            if (branchCount++ >= branchLimit) {
                break;
            }
            int metricCount = 0;
            for (Map<String, Object> m : metrics) {
                if (metricCount++ >= 4) {
                    break;
                }
                sb.append(b.get("branch_code")).append(',')
                        .append(b.get("branch_name")).append(',')
                        .append(m.get("metric_code")).append(',')
                        .append(m.get("metric_name")).append(',')
                        .append(period).append(',')
                        .append(target ? "500" : "520").append("\r\n");
            }
        }
        return sb.toString();
    }

    /* ------------------------------------------------------------------ */
    /* 文件解析                                                            */
    /* ------------------------------------------------------------------ */

    private record ParsedFile(List<String> headers, List<Map<String, String>> rows) {
    }

    private ParsedFile parse(byte[] bytes, String ext) {
        try {
            if ("csv".equals(ext)) {
                return parseCsv(bytes);
            }
            return parseExcel(bytes);
        } catch (BizException e) {
            throw e;
        } catch (Exception e) {
            throw new BizException("文件解析失败，请确认文件为有效的 Excel / CSV：" + e.getMessage());
        }
    }

    private ParsedFile parseCsv(byte[] bytes) throws IOException {
        String content = new String(bytes, StandardCharsets.UTF_8);
        if (content.startsWith("\ufeff")) {
            content = content.substring(1);
        }
        String[] lines = content.split("\r\n|\n|\r");
        List<List<String>> matrix = new ArrayList<>();
        for (String line : lines) {
            if (line.isBlank()) {
                continue;
            }
            matrix.add(splitCsvLine(line));
        }
        return toParsed(matrix);
    }

    private ParsedFile parseExcel(byte[] bytes) throws IOException {
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = workbook.getSheetAt(0);
            if (sheet == null) {
                throw new BizException("文件中没有可解析的工作表");
            }
            DataFormatter formatter = new DataFormatter();
            List<List<String>> matrix = new ArrayList<>();
            for (Row row : sheet) {
                List<String> cells = new ArrayList<>();
                int last = Math.max(row.getLastCellNum(), 0);
                boolean hasValue = false;
                for (int i = 0; i < last; i++) {
                    Cell cell = row.getCell(i);
                    String v = cell == null ? "" : formatter.formatCellValue(cell);
                    if (!v.isBlank()) {
                        hasValue = true;
                    }
                    cells.add(v);
                }
                if (hasValue) {
                    matrix.add(cells);
                }
            }
            return toParsed(matrix);
        }
    }

    private ParsedFile toParsed(List<List<String>> matrix) {
        if (matrix.isEmpty()) {
            return new ParsedFile(List.of(), List.of());
        }
        List<String> headerRow = matrix.get(0);
        List<String> headers = new ArrayList<>();
        List<Integer> indexes = new ArrayList<>();
        for (int i = 0; i < headerRow.size(); i++) {
            String h = headerRow.get(i) == null ? "" : headerRow.get(i).trim();
            if (!h.isEmpty()) {
                headers.add(h);
                indexes.add(i);
            }
        }
        List<Map<String, String>> rows = new ArrayList<>();
        for (int r = 1; r < matrix.size(); r++) {
            List<String> line = matrix.get(r);
            Map<String, String> row = new LinkedHashMap<>();
            boolean any = false;
            for (int i = 0; i < headers.size(); i++) {
                int idx = indexes.get(i);
                String v = idx < line.size() ? line.get(idx) : "";
                v = v == null ? "" : v.trim();
                if (!v.isEmpty()) {
                    any = true;
                }
                row.put(headers.get(i), v);
            }
            if (any) {
                rows.add(row);
            }
        }
        return new ParsedFile(headers, rows);
    }

    private List<String> splitCsvLine(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    current.append(c);
                }
            } else if (c == '"') {
                inQuotes = true;
            } else if (c == ',') {
                cells.add(current.toString().trim());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        cells.add(current.toString().trim());
        return cells;
    }

    /* ------------------------------------------------------------------ */
    /* 辅助                                                                */
    /* ------------------------------------------------------------------ */

    private Map<String, Object> resolveBranch(String code, String name) {
        if (code != null && !code.isBlank()) {
            Map<String, Object> byCode = baseDataRepository.findBranchByCode(code.trim());
            if (byCode != null) {
                return byCode;
            }
        }
        if (name != null && !name.isBlank()) {
            return baseDataRepository.findBranchByName(name.trim());
        }
        return null;
    }

    private Map<String, Object> resolveMetric(String code, String name) {
        if (code != null && !code.isBlank()) {
            Map<String, Object> byCode = baseDataRepository.findMetric(code.trim().toUpperCase());
            if (byCode != null) {
                return byCode;
            }
            byCode = baseDataRepository.findMetric(code.trim());
            if (byCode != null) {
                return byCode;
            }
        }
        if (name != null && !name.isBlank()) {
            return baseDataRepository.findMetricByName(name.trim());
        }
        return null;
    }

    private String normalizeBiz(String bizType) {
        if (bizType == null || bizType.isBlank()) {
            throw new BizException("导入类型不能为空（TARGET / ACTUAL）");
        }
        String biz = bizType.trim().toUpperCase();
        if (!"TARGET".equals(biz) && !"ACTUAL".equals(biz)) {
            throw new BizException("导入类型非法，仅支持 TARGET / ACTUAL");
        }
        return biz;
    }

    private String extensionOf(String fileName) {
        int idx = fileName.lastIndexOf('.');
        return idx < 0 ? "" : fileName.substring(idx + 1).toLowerCase();
    }

    private String sha256(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(bytes);
            StringBuilder sb = new StringBuilder();
            for (byte b : hash) {
                sb.append(String.format("%02x", b));
            }
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    private String clean(String header) {
        return header == null ? "" : header.replaceAll("\\s", "");
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }

    private Map<String, Object> readJson(String json) {
        try {
            return objectMapper.readValue(json, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            return Map.of();
        }
    }

    private String safe(Object v) {
        return v == null ? "" : String.valueOf(v);
    }

    private String trimToNull(String v) {
        if (v == null) {
            return null;
        }
        String s = v.trim();
        return s.isEmpty() ? null : s;
    }

    private String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }
}

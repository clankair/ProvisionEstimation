package com.township.accrual.repository;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;

@Repository
public class ImportRepository {

    private final NamedParameterJdbcTemplate jdbc;

    public ImportRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String BATCH_SELECT = """
            SELECT i.id, i.batch_no, i.biz_type, i.period, i.branch_id, i.file_name, i.file_size, i.file_hash,
                   i.total_rows, i.success_rows, i.fail_rows, i.status, i.error_msg, i.uploader_id,
                   DATE_FORMAT(i.created_at, '%Y-%m-%d %H:%i:%s')  AS created_at,
                   DATE_FORMAT(i.finished_at, '%Y-%m-%d %H:%i:%s') AS finished_at,
                   COALESCE(b.branch_name, '全量') AS branch_name,
                   COALESCE(u.real_name, '-')      AS uploader_name
            FROM imp_batch i
            LEFT JOIN org_branch b ON b.id = i.branch_id
            LEFT JOIN sys_user u ON u.id = i.uploader_id
            """;

    public String nextBatchNo(String dayPrefix) {
        List<String> max = jdbc.queryForList(
                "SELECT MAX(batch_no) FROM imp_batch WHERE batch_no LIKE :prefix",
                new MapSqlParameterSource("prefix", dayPrefix + "%"), String.class);
        String last = max.isEmpty() ? null : max.get(0);
        int seq = 1;
        if (last != null && last.length() > dayPrefix.length()) {
            try {
                seq = Integer.parseInt(last.substring(dayPrefix.length())) + 1;
            } catch (NumberFormatException ignored) {
                seq = 1;
            }
        }
        return dayPrefix + String.format("%04d", seq);
    }

    public Long insertBatch(Map<String, Object> batch) {
        KeyHolder keyHolder = new GeneratedKeyHolder();
        jdbc.update("""
                        INSERT INTO imp_batch (batch_no, biz_type, period, branch_id, file_name, file_size, file_hash,
                                               total_rows, success_rows, fail_rows, status, error_msg, uploader_id)
                        VALUES (:batchNo, :bizType, :period, :branchId, :fileName, :fileSize, :fileHash,
                                :totalRows, :successRows, :failRows, :status, :errorMsg, :uploaderId)
                        """,
                new MapSqlParameterSource(batch), keyHolder, new String[]{"id"});
        return keyHolder.getKey() == null ? null : keyHolder.getKey().longValue();
    }

    public void updateBatchParsed(Long id, int totalRows, int successRows, int failRows, int status,
                                  String errorMsg, String fileHash) {
        jdbc.update("""
                        UPDATE imp_batch SET total_rows = :total, success_rows = :success, fail_rows = :fail,
                               status = :status, error_msg = :errorMsg, file_hash = :fileHash
                        WHERE id = :id
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("total", totalRows)
                        .addValue("success", successRows)
                        .addValue("fail", failRows)
                        .addValue("status", status)
                        .addValue("errorMsg", errorMsg)
                        .addValue("fileHash", fileHash));
    }

    public void markCommitted(Long id, int status, String errorMsg) {
        jdbc.update("""
                        UPDATE imp_batch SET status = :status, error_msg = :errorMsg, finished_at = NOW()
                        WHERE id = :id
                        """,
                new MapSqlParameterSource()
                        .addValue("id", id)
                        .addValue("status", status)
                        .addValue("errorMsg", errorMsg));
    }

    public void insertDetails(List<Map<String, Object>> details) {
        if (details == null || details.isEmpty()) {
            return;
        }
        MapSqlParameterSource[] batch = details.stream()
                .map(d -> new MapSqlParameterSource(d))
                .toArray(MapSqlParameterSource[]::new);
        jdbc.batchUpdate("""
                INSERT INTO imp_batch_detail (batch_id, row_no, row_data, valid_flag, error_msg)
                VALUES (:batchId, :rowNo, :rowData, :validFlag, :errorMsg)
                """, batch);
    }

    public void deleteDetails(Long batchId) {
        jdbc.update("DELETE FROM imp_batch_detail WHERE batch_id = :batchId",
                new MapSqlParameterSource("batchId", batchId));
    }

    public List<Map<String, Object>> listDetails(Long batchId) {
        return jdbc.queryForList("""
                SELECT id, batch_id, row_no, CAST(row_data AS CHAR) AS row_data, valid_flag, error_msg,
                       DATE_FORMAT(created_at, '%Y-%m-%d %H:%i:%s') AS created_at
                FROM imp_batch_detail WHERE batch_id = :batchId ORDER BY row_no
                """, new MapSqlParameterSource("batchId", batchId));
    }

    public Map<String, Object> findBatch(Long id) {
        List<Map<String, Object>> rows = jdbc.queryForList(BATCH_SELECT + " WHERE i.id = :id",
                new MapSqlParameterSource("id", id));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Map<String, Object> findByHash(String hash) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                BATCH_SELECT + " WHERE i.file_hash = :hash AND i.status IN (2, 3) ORDER BY i.id DESC LIMIT 1",
                new MapSqlParameterSource("hash", hash));
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<Map<String, Object>> query(String bizType, String period, String keyword, Long branchId,
                                           Long uploaderId) {
        StringBuilder sql = new StringBuilder(BATCH_SELECT).append(" WHERE 1 = 1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        if (bizType != null && !bizType.isBlank()) {
            sql.append(" AND i.biz_type = :bizType");
            params.addValue("bizType", bizType);
        }
        if (period != null && !period.isBlank()) {
            sql.append(" AND i.period = :period");
            params.addValue("period", period);
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (i.batch_no LIKE :kw OR i.file_name LIKE :kw)");
            params.addValue("kw", "%" + keyword.trim() + "%");
        }
        if (branchId != null) {
            sql.append(" AND i.branch_id = :branchId");
            params.addValue("branchId", branchId);
        }
        if (uploaderId != null) {
            sql.append(" AND i.uploader_id = :uploaderId");
            params.addValue("uploaderId", uploaderId);
        }
        sql.append(" ORDER BY i.batch_no DESC");
        return jdbc.queryForList(sql.toString(), params);
    }

    public List<Map<String, Object>> recent(int limit) {
        return jdbc.queryForList(BATCH_SELECT + " ORDER BY i.id DESC LIMIT :limit",
                new MapSqlParameterSource("limit", limit));
    }

    public List<Map<String, Object>> mappings(String bizType) {
        return jdbc.queryForList("""
                SELECT id, biz_type, source_header, field_code, required, seq, status
                FROM imp_field_mapping WHERE biz_type = :bizType AND status = 1 ORDER BY seq
                """, new MapSqlParameterSource("bizType", bizType));
    }
}

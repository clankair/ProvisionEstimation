-- =============================================================
-- 乡镇负责人计提测算系统 - 初始化数据（脱敏样例）
-- 依赖：init_schema.sql 已执行
-- 说明：
--   1. 本脚本只写入字典数据（角色/单位/指标/期间/字段映射/规则版本）
--      与按规则生成的脱敏样例数值，不含任何真实业务数据；
--   2. 可重复执行（INSERT IGNORE / ON DUPLICATE KEY UPDATE）；
--   3. 登录账号由后端首次启动时自动创建（admin / city / bf01 / bf03），
--      初始密码取自环境变量 ACCRUAL_DEFAULT_PASSWORD（未设置时为 change_me），
--      密码使用 BCrypt 存储，不在 SQL 中明文出现；
--   4. 执行方式（密码请替换为本地实际值，切勿把真实口令写入仓库）：
--      mysql -u<用户名> -p --default-character-set=utf8mb4 < init_data.sql
-- =============================================================

USE township_accrual;
SET NAMES utf8mb4;

-- -------------------------------------------------------------
-- 一、角色
-- -------------------------------------------------------------
INSERT INTO sys_role (role_code, role_name, data_scope, remark) VALUES
  ('SYS_ADMIN',   '系统管理员',   'ALL',  '维护规则、基础数据、用户与权限'),
  ('CITY_ADMIN',  '市公司管理员', 'ALL',  '统一导入/录入完成值，查看全量计提结果'),
  ('BRANCH_USER', '分公司用户',   'SELF', '录入/导入本单位目标，查看本单位结果')
AS new
ON DUPLICATE KEY UPDATE role_name = new.role_name, data_scope = new.data_scope, remark = new.remark;

-- -------------------------------------------------------------
-- 二、组织单位（市公司本级 + 12 个分公司，全部为虚构示例值）
-- -------------------------------------------------------------
INSERT INTO org_branch (branch_code, branch_name, parent_code, leader_name, status) VALUES
  ('CITY', '市公司本级', NULL,   '—',        1),
  ('BF01', '示例分公司01', 'CITY', '示例负责人01', 1),
  ('BF02', '示例分公司02', 'CITY', '示例负责人02', 1),
  ('BF03', '示例分公司03', 'CITY', '示例负责人03', 1),
  ('BF04', '示例分公司04', 'CITY', '示例负责人04', 1),
  ('BF05', '示例分公司05', 'CITY', '示例负责人05', 1),
  ('BF06', '示例分公司06', 'CITY', '示例负责人06', 1),
  ('BF07', '示例分公司07', 'CITY', '示例负责人07', 1),
  ('BF08', '示例分公司08', 'CITY', '示例负责人08', 1),
  ('BF09', '示例分公司09', 'CITY', '示例负责人09', 1),
  ('BF10', '示例分公司10', 'CITY', '示例负责人10', 1),
  ('BF11', '示例分公司11', 'CITY', '示例负责人11', 1),
  ('BF12', '示例分公司12', 'CITY', '示例负责人12', 1)
AS new
ON DUPLICATE KEY UPDATE branch_name = new.branch_name, parent_code = new.parent_code,
                        leader_name = new.leader_name, status = new.status;

-- -------------------------------------------------------------
-- 三、指标字典
-- -------------------------------------------------------------
INSERT INTO acc_metric (metric_code, metric_name, unit, value_scale, status, remark) VALUES
  ('REV',    '营业收入',     '万元', 2, 1, '按目标值分档计提，单位万元'),
  ('BB',     '宽带用户净增', '户',   0, 1, '按完成率分档固定金额计提'),
  ('MOBILE', '移网用户净增', '户',   0, 1, '规则处于草稿状态，暂不参与测算'),
  ('GOV',    '政企收入',     '万元', 2, 1, '按完成值比例计提'),
  ('AR',     '应收账款回收率', '%',  2, 1, '暂无生效规则，测算时跳过')
AS new
ON DUPLICATE KEY UPDATE metric_name = new.metric_name, unit = new.unit,
                        value_scale = new.value_scale, status = new.status, remark = new.remark;

-- -------------------------------------------------------------
-- 四、考核期间
-- -------------------------------------------------------------
INSERT INTO acc_period (period, period_name, start_date, end_date, status) VALUES
  ('2026-10', '2026年10月', '2026-10-01', '2026-10-31', 0),
  ('2026-11', '2026年11月', '2026-11-01', '2026-11-30', 1),
  ('2026-12', '2026年12月', '2026-12-01', '2026-12-31', 1)
AS new
ON DUPLICATE KEY UPDATE period_name = new.period_name, start_date = new.start_date,
                        end_date = new.end_date, status = new.status;

-- -------------------------------------------------------------
-- 五、导入表头字段映射（表头自动识别依据）
-- -------------------------------------------------------------
INSERT INTO imp_field_mapping (biz_type, source_header, field_code, required, seq, status) VALUES
  ('TARGET', '单位编码', 'branchCode',  1, 1, 1),
  ('TARGET', '乡镇编码', 'branchCode',  1, 2, 1),
  ('TARGET', '单位名称', 'branchName',  0, 3, 1),
  ('TARGET', '乡镇名称', 'branchName',  0, 4, 1),
  ('TARGET', '指标编码', 'metricCode',  0, 5, 1),
  ('TARGET', '指标名称', 'metricName',  0, 6, 1),
  ('TARGET', '期间',     'period',      0, 7, 1),
  ('TARGET', '月份',     'period',      0, 8, 1),
  ('TARGET', '目标值',   'targetValue', 1, 9, 1),
  ('TARGET', '目标',     'targetValue', 1, 10, 1),
  ('ACTUAL', '单位编码', 'branchCode',  1, 1, 1),
  ('ACTUAL', '乡镇编码', 'branchCode',  1, 2, 1),
  ('ACTUAL', '单位名称', 'branchName',  0, 3, 1),
  ('ACTUAL', '乡镇名称', 'branchName',  0, 4, 1),
  ('ACTUAL', '指标编码', 'metricCode',  0, 5, 1),
  ('ACTUAL', '指标名称', 'metricName',  0, 6, 1),
  ('ACTUAL', '期间',     'period',      0, 7, 1),
  ('ACTUAL', '月份',     'period',      0, 8, 1),
  ('ACTUAL', '完成值',   'actualValue', 1, 9, 1),
  ('ACTUAL', '完成量',   'actualValue', 1, 10, 1)
AS new
ON DUPLICATE KEY UPDATE field_code = new.field_code, required = new.required,
                        seq = new.seq, status = new.status;

-- -------------------------------------------------------------
-- 六、规则版本 + 阶梯档位（示例：阶梯/比例/固定、封顶、保底、否决项、生效期间）
-- -------------------------------------------------------------
INSERT INTO acc_rule (id, rule_code, version, rule_name, metric_code, start_period, end_period,
                      calc_mode, base_type, base_amount, tier_field, cap_amount, floor_amount,
                      veto_enabled, veto_condition, veto_amount, status, remark, created_by) VALUES
  (1, 'R-REV-001', 1, '乡镇营业收入计提（2026上半年）', 'REV', '2026-01', '2026-06',
      'TIER', 'TARGET', NULL, 'RATE', 50000.00, 1000.00, 1, 'RATE<0.6', 0.00, 2, '已被 v2 替代', NULL),
  (2, 'R-REV-001', 2, '乡镇营业收入计提（现行）', 'REV', '2026-07', NULL,
      'TIER', 'TARGET', NULL, 'RATE', 60000.00, 1500.00, 1, 'RATE<0.6', 0.00, 1, '提高达标档计提比例，封顶上调至 6 万元', NULL),
  (3, 'R-REV-001', 3, '乡镇营业收入计提（2027草案）', 'REV', '2027-01', NULL,
      'TIER', 'TARGET', NULL, 'RATE', 80000.00, 1500.00, 1, 'RATE<0.65', 0.00, 0, '草案：否决线下调至 65%，封顶 8 万元，待审批', NULL),
  (4, 'R-BB-001', 1, '宽带用户净增计提', 'BB', '2026-01', NULL,
      'TIER', 'ACTUAL', NULL, 'RATE', 3600.00, NULL, 1, 'RATE<0.5', 0.00, 1, '按完成率分档，固定金额计提', NULL),
  (5, 'R-GOV-001', 1, '政企收入计提', 'GOV', '2026-01', NULL,
      'RATE', 'ACTUAL', NULL, 'ACTUAL', 20000.00, 800.00, 0, NULL, 0.00, 1, '按完成值 1.5% 计提，封顶 2 万元', NULL),
  (6, 'R-MOB-001', 1, '移网用户净增计提（草案）', 'MOBILE', '2026-10', NULL,
      'TIER', 'ACTUAL', NULL, 'RATE', 4000.00, NULL, 0, NULL, 0.00, 0, '规则尚未生效，暂不参与测算', NULL)
AS new
ON DUPLICATE KEY UPDATE rule_name = new.rule_name, metric_code = new.metric_code,
                        start_period = new.start_period, end_period = new.end_period,
                        calc_mode = new.calc_mode, base_type = new.base_type,
                        tier_field = new.tier_field, cap_amount = new.cap_amount,
                        floor_amount = new.floor_amount, veto_enabled = new.veto_enabled,
                        veto_condition = new.veto_condition, veto_amount = new.veto_amount,
                        status = new.status, remark = new.remark;

DELETE FROM acc_rule_tier WHERE rule_id IN (1, 2, 3, 4, 5, 6);

INSERT INTO acc_rule_tier (rule_id, seq, lower_bound, upper_bound, rate, fixed_amount, formula) VALUES
  (1, 1, NULL, 0.8000, 0.001500, NULL, NULL),
  (1, 2, 0.8000, 1.0000, 0.003000, NULL, NULL),
  (1, 3, 1.0000, 1.2000, 0.005000, NULL, NULL),
  (1, 4, 1.2000, NULL,   0.008000, NULL, NULL),
  (2, 1, NULL, 0.8000, 0.002000, NULL, NULL),
  (2, 2, 0.8000, 1.0000, 0.004000, NULL, NULL),
  (2, 3, 1.0000, 1.2000, 0.006000, NULL, NULL),
  (2, 4, 1.2000, NULL,   0.010000, NULL, NULL),
  (3, 1, NULL, 0.8000, 0.002500, NULL, NULL),
  (3, 2, 0.8000, 1.0000, 0.004500, NULL, NULL),
  (3, 3, 1.0000, 1.2000, 0.007000, NULL, NULL),
  (3, 4, 1.2000, NULL,   0.011000, NULL, NULL),
  (4, 1, NULL, 0.8000, NULL, 0.00, NULL),
  (4, 2, 0.8000, 1.0000, NULL, 1800.00, NULL),
  (4, 3, 1.0000, 1.2000, NULL, 2600.00, NULL),
  (4, 4, 1.2000, NULL,   NULL, 3600.00, NULL),
  (5, 1, NULL, NULL, 0.015000, NULL, NULL),
  (6, 1, NULL, 0.9000, NULL, 0.00, NULL),
  (6, 2, 0.9000, 1.0000, NULL, 2000.00, NULL),
  (6, 3, 1.0000, NULL,   NULL, 3200.00, NULL);

-- -------------------------------------------------------------
-- 七、脱敏样例数值（按期间 + 单位 + 指标确定性生成，仅用于功能演示）
--     目标值 = 指标基准值 × (0.85 ~ 1.15)
--     完成值 = 目标值 × (0.55 ~ 1.24)，覆盖达标、接近达标、低于否决线等场景
-- -------------------------------------------------------------
INSERT IGNORE INTO acc_target (period, branch_id, metric_code, target_value, data_source)
SELECT p.period,
       b.id,
       m.metric_code,
       ROUND((CASE m.metric_code
                WHEN 'REV' THEN 520
                WHEN 'BB' THEN 220
                WHEN 'MOBILE' THEN 320
                WHEN 'GOV' THEN 88
                ELSE 90 END) * (0.85 + (CRC32(CONCAT(p.period, b.branch_code, m.metric_code)) % 31) / 100), 2),
       'MANUAL'
FROM acc_period p
JOIN org_branch b ON b.branch_code <> 'CITY'
JOIN acc_metric m
WHERE p.period IN ('2026-11', '2026-12');

INSERT IGNORE INTO acc_actual (period, branch_id, metric_code, actual_value, data_source)
SELECT t.period,
       t.branch_id,
       t.metric_code,
       ROUND(t.target_value * (0.55 + (CRC32(CONCAT('A', t.period, t.branch_id, t.metric_code)) % 70) / 100), 2),
       'EXCEL'
FROM acc_target t
WHERE t.period IN ('2026-11', '2026-12');

-- =============================================================
-- 脚本结束
-- =============================================================

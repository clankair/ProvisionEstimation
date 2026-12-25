-- =============================================================
-- 乡镇负责人计提测算系统 - 数据库初始化脚本
-- 目标环境：MySQL 8.4.9，utf8mb4 / utf8mb4_0900_ai_ci，时区 +08:00
-- 数据库名：township_accrual（文档未指定库名，按业务命名推断）
--
-- 说明：
--   1. 本脚本只创建库、表、主键、索引、外键与注释，不写入业务数据；
--   2. 可重复执行：先按外键依赖逆序 DROP TABLE IF EXISTS；
--   3. 执行方式（密码请替换为本地实际值，切勿把真实口令写入仓库）：
--      mysql -u<用户名> -p --default-character-set=utf8mb4 < init_schema.sql
-- =============================================================

CREATE DATABASE IF NOT EXISTS township_accrual
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_0900_ai_ci;

USE township_accrual;

SET NAMES utf8mb4;

-- -------------------------------------------------------------
-- 清理旧表（逆序，避免外键约束报错）
-- -------------------------------------------------------------
SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS sys_oper_log;
DROP TABLE IF EXISTS acc_result;
DROP TABLE IF EXISTS acc_actual;
DROP TABLE IF EXISTS acc_target;
DROP TABLE IF EXISTS acc_rule_tier;
DROP TABLE IF EXISTS acc_rule;
DROP TABLE IF EXISTS imp_field_mapping;
DROP TABLE IF EXISTS imp_batch_detail;
DROP TABLE IF EXISTS imp_batch;
DROP TABLE IF EXISTS acc_metric;
DROP TABLE IF EXISTS acc_period;
DROP TABLE IF EXISTS sys_user;
DROP TABLE IF EXISTS org_branch;
DROP TABLE IF EXISTS sys_role;
SET FOREIGN_KEY_CHECKS = 1;

-- -------------------------------------------------------------
-- 一、角色与用户（权限控制：系统管理员 / 市公司管理员 / 分公司用户）
-- -------------------------------------------------------------
CREATE TABLE sys_role (
  role_code   VARCHAR(32)  NOT NULL                      COMMENT '角色编码：SYS_ADMIN系统管理员/CITY_ADMIN市公司管理员/BRANCH_USER分公司用户',
  role_name   VARCHAR(64)  NOT NULL                      COMMENT '角色名称',
  data_scope  VARCHAR(16)  NOT NULL DEFAULT 'SELF'       COMMENT '数据范围：ALL全部单位/SELF本单位',
  remark      VARCHAR(255) NULL                          COMMENT '备注',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (role_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '角色表';

CREATE TABLE org_branch (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT   COMMENT '主键',
  branch_code  VARCHAR(32)     NOT NULL                  COMMENT '单位编码',
  branch_name  VARCHAR(128)    NOT NULL                  COMMENT '单位名称（分公司/乡镇）',
  parent_code  VARCHAR(32)     NULL                      COMMENT '上级单位编码，市公司本级为空',
  leader_name  VARCHAR(64)     NULL                      COMMENT '乡镇负责人姓名',
  status       TINYINT         NOT NULL DEFAULT 1        COMMENT '状态：1启用 0停用',
  created_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at   DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_branch_code (branch_code),
  KEY idx_branch_parent (parent_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '基础数据-组织单位（分公司/乡镇）';

CREATE TABLE sys_user (
  id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  username       VARCHAR(64)     NOT NULL                COMMENT '登录账号',
  password_hash  VARCHAR(128)    NOT NULL                COMMENT '密码摘要（BCrypt）',
  real_name      VARCHAR(64)     NOT NULL                COMMENT '姓名',
  role_code      VARCHAR(32)     NOT NULL                COMMENT '角色编码（sys_role.role_code）',
  branch_id      BIGINT UNSIGNED NULL                    COMMENT '所属单位ID；市公司管理员/系统管理员可为空',
  status         TINYINT         NOT NULL DEFAULT 1      COMMENT '状态：1启用 0停用',
  last_login_at  DATETIME        NULL                    COMMENT '最近登录时间',
  created_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_user_username (username),
  KEY idx_user_branch (branch_id),
  KEY idx_user_role (role_code),
  CONSTRAINT fk_user_role   FOREIGN KEY (role_code) REFERENCES sys_role (role_code),
  CONSTRAINT fk_user_branch FOREIGN KEY (branch_id) REFERENCES org_branch (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '系统用户表';

-- -------------------------------------------------------------
-- 二、基础数据：考核期间、指标字典
-- -------------------------------------------------------------
CREATE TABLE acc_period (
  period       CHAR(7)     NOT NULL                      COMMENT '考核期间 yyyy-MM',
  period_name  VARCHAR(32) NOT NULL                      COMMENT '期间名称，如 2026年12月',
  start_date   DATE        NOT NULL                      COMMENT '期间开始日期',
  end_date     DATE        NOT NULL                      COMMENT '期间结束日期',
  status       TINYINT     NOT NULL DEFAULT 1            COMMENT '状态：1进行中 0已封存',
  created_at   DATETIME    NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (period)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '基础数据-考核期间';

CREATE TABLE acc_metric (
  metric_code  VARCHAR(32)  NOT NULL                     COMMENT '指标编码',
  metric_name  VARCHAR(64)  NOT NULL                     COMMENT '指标名称',
  unit         VARCHAR(16)  NULL                         COMMENT '计量单位',
  value_scale  TINYINT      NOT NULL DEFAULT 2           COMMENT '数值小数位',
  status       TINYINT      NOT NULL DEFAULT 1           COMMENT '状态：1启用 0停用',
  remark       VARCHAR(255) NULL                         COMMENT '备注',
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (metric_code)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '基础数据-指标字典';

-- -------------------------------------------------------------
-- 三、导入批次（目标 / 完成值 Excel 拖入导入）
-- -------------------------------------------------------------
CREATE TABLE imp_batch (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT  COMMENT '主键',
  batch_no      VARCHAR(40)     NOT NULL                 COMMENT '批次号，如 IMP202612250001',
  biz_type      VARCHAR(16)     NOT NULL                 COMMENT '导入类型：TARGET目标/ACTUAL完成值',
  period        CHAR(7)         NOT NULL                 COMMENT '导入期间 yyyy-MM',
  branch_id     BIGINT UNSIGNED NULL                     COMMENT '所属单位ID；分公司导入目标时必填，市公司导入完成值可为空',
  file_name     VARCHAR(255)    NOT NULL                 COMMENT '上传文件名',
  file_size     BIGINT          NOT NULL DEFAULT 0       COMMENT '文件字节数',
  file_hash     CHAR(64)        NULL                     COMMENT '文件SHA-256，用于重复导入校验',
  total_rows    INT             NOT NULL DEFAULT 0       COMMENT '解析总行数',
  success_rows  INT             NOT NULL DEFAULT 0       COMMENT '成功行数',
  fail_rows     INT             NOT NULL DEFAULT 0       COMMENT '失败行数',
  status        TINYINT         NOT NULL DEFAULT 0       COMMENT '状态：0待解析 1解析中 2成功 3部分失败 4失败',
  error_msg     VARCHAR(500)    NULL                     COMMENT '失败原因摘要',
  uploader_id   BIGINT UNSIGNED NOT NULL                 COMMENT '上传人ID',
  created_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
  finished_at   DATETIME        NULL                     COMMENT '解析完成时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_batch_no (batch_no),
  KEY idx_batch_biz_period (biz_type, period),
  KEY idx_batch_hash (file_hash),
  KEY idx_batch_uploader (uploader_id),
  CONSTRAINT fk_batch_branch   FOREIGN KEY (branch_id) REFERENCES org_branch (id),
  CONSTRAINT fk_batch_uploader FOREIGN KEY (uploader_id) REFERENCES sys_user (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '导入批次表';

CREATE TABLE imp_batch_detail (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT    COMMENT '主键',
  batch_id    BIGINT UNSIGNED NOT NULL                   COMMENT '批次ID（imp_batch.id）',
  row_no      INT             NOT NULL                   COMMENT 'Excel数据行号（从1开始，不含表头）',
  row_data    JSON            NULL                       COMMENT '该行原始解析内容（键值对）',
  valid_flag  TINYINT         NOT NULL DEFAULT 1         COMMENT '校验结果：1通过 0不通过',
  error_msg   VARCHAR(255)    NULL                       COMMENT '行级校验错误信息',
  created_at  DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_detail_batch_row (batch_id, row_no),
  KEY idx_detail_valid (batch_id, valid_flag),
  CONSTRAINT fk_detail_batch FOREIGN KEY (batch_id) REFERENCES imp_batch (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '导入批次行明细（预览与校验结果）';

CREATE TABLE imp_field_mapping (
  id             BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  biz_type       VARCHAR(16)     NOT NULL                COMMENT '导入类型：TARGET/ACTUAL',
  source_header  VARCHAR(128)    NOT NULL                COMMENT 'Excel表头原文（别名）',
  field_code     VARCHAR(64)     NOT NULL                COMMENT '系统字段编码，如 branchCode/targetValue/actualValue',
  required       TINYINT         NOT NULL DEFAULT 0      COMMENT '是否必填：1是 0否',
  seq            INT             NOT NULL DEFAULT 0      COMMENT '识别顺序',
  status         TINYINT         NOT NULL DEFAULT 1      COMMENT '状态：1启用 0停用',
  created_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at     DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_mapping_biz_header (biz_type, source_header),
  KEY idx_mapping_biz (biz_type, status)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '导入表头字段映射配置';

-- -------------------------------------------------------------
-- 四、规则配置（版本化，支持阶梯/封顶/保底/否决项/生效期间）
-- -------------------------------------------------------------
CREATE TABLE acc_rule (
  id               BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  rule_code        VARCHAR(32)     NOT NULL              COMMENT '规则编码，同一编码多版本共用',
  version          INT             NOT NULL DEFAULT 1    COMMENT '版本号，从1递增',
  rule_name        VARCHAR(128)    NOT NULL              COMMENT '规则名称',
  metric_code      VARCHAR(32)     NOT NULL              COMMENT '适用指标编码（acc_metric.metric_code）',
  start_period     CHAR(7)         NOT NULL              COMMENT '生效起始期间 yyyy-MM',
  end_period       CHAR(7)         NULL                  COMMENT '生效结束期间 yyyy-MM，空表示长期有效',
  calc_mode        VARCHAR(16)     NOT NULL DEFAULT 'TIER' COMMENT '计算方式：TIER阶梯/RATE比例/FIXED固定',
  base_type        VARCHAR(16)     NOT NULL DEFAULT 'TARGET' COMMENT '计基类型：TARGET目标值/ACTUAL完成值/FIXED固定金额',
  base_amount      DECIMAL(18,2)   NULL                  COMMENT '固定计基金额，base_type=FIXED 时使用',
  tier_field       VARCHAR(16)     NOT NULL DEFAULT 'RATE' COMMENT '阶梯分档依据：RATE完成率/ACTUAL完成值',
  cap_amount       DECIMAL(18,2)   NULL                  COMMENT '封顶金额，空表示不封顶',
  floor_amount     DECIMAL(18,2)   NULL                  COMMENT '保底金额，空表示不保底',
  veto_enabled     TINYINT         NOT NULL DEFAULT 0    COMMENT '是否启用否决项：1是 0否',
  veto_condition   VARCHAR(255)    NULL                  COMMENT '否决条件表达式，如 RATE<0.6',
  veto_amount      DECIMAL(18,2)   NOT NULL DEFAULT 0.00 COMMENT '触发否决后的计提金额',
  status           TINYINT         NOT NULL DEFAULT 0    COMMENT '状态：0草稿 1生效 2停用',
  remark           VARCHAR(255)    NULL                  COMMENT '版本说明',
  created_by       BIGINT UNSIGNED NULL                  COMMENT '创建人ID',
  created_at       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at       DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_rule_code_version (rule_code, version),
  KEY idx_rule_metric (metric_code),
  KEY idx_rule_period (start_period, end_period),
  KEY idx_rule_status (rule_code, status, start_period),
  CONSTRAINT fk_rule_metric FOREIGN KEY (metric_code) REFERENCES acc_metric (metric_code),
  CONSTRAINT fk_rule_creator FOREIGN KEY (created_by) REFERENCES sys_user (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '规则配置表（按版本管理）';

CREATE TABLE acc_rule_tier (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT  COMMENT '主键',
  rule_id       BIGINT UNSIGNED NOT NULL                 COMMENT '规则版本ID（acc_rule.id）',
  seq           INT             NOT NULL                 COMMENT '档位序号，从1开始',
  lower_bound   DECIMAL(18,4)   NULL                     COMMENT '档位下限（含），空表示无下限',
  upper_bound   DECIMAL(18,4)   NULL                     COMMENT '档位上限（不含），空表示无上限',
  rate          DECIMAL(10,6)   NULL                     COMMENT '该档计提比例',
  fixed_amount  DECIMAL(18,2)   NULL                     COMMENT '该档固定计提金额',
  formula       VARCHAR(255)    NULL                     COMMENT '自定义计算公式，如 BASE*RATE',
  PRIMARY KEY (id),
  UNIQUE KEY uk_tier_rule_seq (rule_id, seq),
  CONSTRAINT fk_tier_rule FOREIGN KEY (rule_id) REFERENCES acc_rule (id) ON DELETE CASCADE
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '规则阶梯档位表';

-- -------------------------------------------------------------
-- 五、目标 / 完成值
-- -------------------------------------------------------------
CREATE TABLE acc_target (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT  COMMENT '主键',
  period        CHAR(7)         NOT NULL                 COMMENT '考核期间 yyyy-MM',
  branch_id     BIGINT UNSIGNED NOT NULL                 COMMENT '单位ID（org_branch.id）',
  metric_code   VARCHAR(32)     NOT NULL                 COMMENT '指标编码（acc_metric.metric_code）',
  target_value  DECIMAL(18,2)   NOT NULL DEFAULT 0.00    COMMENT '目标值',
  batch_id      BIGINT UNSIGNED NULL                     COMMENT '来源导入批次ID，手工录入为空',
  data_source   VARCHAR(16)     NOT NULL DEFAULT 'MANUAL' COMMENT '来源：MANUAL手工录入/EXCEL拖入导入',
  remark        VARCHAR(255)    NULL                     COMMENT '备注',
  created_by    BIGINT UNSIGNED NULL                     COMMENT '创建人ID',
  created_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_target_period_branch_metric (period, branch_id, metric_code),
  KEY idx_target_branch (branch_id),
  KEY idx_target_batch (batch_id),
  KEY idx_target_metric (metric_code),
  CONSTRAINT fk_target_branch  FOREIGN KEY (branch_id) REFERENCES org_branch (id),
  CONSTRAINT fk_target_metric  FOREIGN KEY (metric_code) REFERENCES acc_metric (metric_code),
  CONSTRAINT fk_target_batch   FOREIGN KEY (batch_id) REFERENCES imp_batch (id) ON DELETE SET NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '目标值表';

CREATE TABLE acc_actual (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT  COMMENT '主键',
  period        CHAR(7)         NOT NULL                 COMMENT '考核期间 yyyy-MM',
  branch_id     BIGINT UNSIGNED NOT NULL                 COMMENT '单位ID（org_branch.id）',
  metric_code   VARCHAR(32)     NOT NULL                 COMMENT '指标编码（acc_metric.metric_code）',
  actual_value  DECIMAL(18,2)   NOT NULL DEFAULT 0.00    COMMENT '完成值',
  batch_id      BIGINT UNSIGNED NULL                     COMMENT '来源导入批次ID',
  data_source   VARCHAR(16)     NOT NULL DEFAULT 'EXCEL' COMMENT '来源：EXCEL导入/MANUAL手工录入',
  remark        VARCHAR(255)    NULL                     COMMENT '备注',
  created_by    BIGINT UNSIGNED NULL                     COMMENT '录入人ID',
  created_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at    DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_actual_period_branch_metric (period, branch_id, metric_code),
  KEY idx_actual_branch (branch_id),
  KEY idx_actual_batch (batch_id),
  KEY idx_actual_metric (metric_code),
  CONSTRAINT fk_actual_branch FOREIGN KEY (branch_id) REFERENCES org_branch (id),
  CONSTRAINT fk_actual_metric FOREIGN KEY (metric_code) REFERENCES acc_metric (metric_code),
  CONSTRAINT fk_actual_batch  FOREIGN KEY (batch_id) REFERENCES imp_batch (id) ON DELETE SET NULL
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '完成值表';

-- -------------------------------------------------------------
-- 六、计提结果（每次重算按 期间+单位+指标 覆盖）
-- -------------------------------------------------------------
CREATE TABLE acc_result (
  id                   BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  period               CHAR(7)         NOT NULL           COMMENT '考核期间 yyyy-MM',
  branch_id            BIGINT UNSIGNED NOT NULL           COMMENT '单位ID',
  metric_code          VARCHAR(32)     NOT NULL           COMMENT '指标编码',
  rule_id              BIGINT UNSIGNED NOT NULL           COMMENT '命中规则版本ID（acc_rule.id）',
  rule_code            VARCHAR(32)     NOT NULL           COMMENT '规则编码快照',
  rule_version         INT             NOT NULL           COMMENT '规则版本号快照',
  target_value         DECIMAL(18,2)   NULL               COMMENT '目标值快照',
  actual_value         DECIMAL(18,2)   NULL               COMMENT '完成值快照',
  completion_rate      DECIMAL(12,6)   NULL               COMMENT '完成率（完成值/目标值）',
  base_amount          DECIMAL(18,2)   NULL               COMMENT '计基金额',
  tier_amount          DECIMAL(18,2)   NULL               COMMENT '阶梯/比例计算的原始金额',
  cap_amount           DECIMAL(18,2)   NULL               COMMENT '本次适用封顶金额',
  floor_amount         DECIMAL(18,2)   NULL               COMMENT '本次适用保底金额',
  veto_flag            TINYINT         NOT NULL DEFAULT 0 COMMENT '是否触发否决项：1是 0否',
  final_amount         DECIMAL(18,2)   NOT NULL DEFAULT 0.00 COMMENT '最终计提金额',
  calc_detail          JSON            NULL               COMMENT '计算过程明细（命中档位、公式、调整记录）',
  calc_batch_no        VARCHAR(40)     NULL               COMMENT '本次重算批次号',
  calc_by              BIGINT UNSIGNED NULL               COMMENT '触发人ID',
  calc_time            DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '计算时间',
  PRIMARY KEY (id),
  UNIQUE KEY uk_result_period_branch_metric (period, branch_id, metric_code),
  KEY idx_result_rule (rule_id),
  KEY idx_result_branch (branch_id),
  KEY idx_result_calc_batch (calc_batch_no),
  CONSTRAINT fk_result_branch FOREIGN KEY (branch_id) REFERENCES org_branch (id),
  CONSTRAINT fk_result_metric FOREIGN KEY (metric_code) REFERENCES acc_metric (metric_code),
  CONSTRAINT fk_result_rule   FOREIGN KEY (rule_id) REFERENCES acc_rule (id)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '计提结果表';

-- -------------------------------------------------------------
-- 七、操作日志
-- -------------------------------------------------------------
CREATE TABLE sys_oper_log (
  id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  user_id         BIGINT UNSIGNED NULL                    COMMENT '操作人ID',
  username        VARCHAR(64)     NULL                    COMMENT '操作人账号快照',
  role_code       VARCHAR(32)     NULL                    COMMENT '操作人角色快照',
  module          VARCHAR(32)     NOT NULL                COMMENT '模块：TARGET/ACTUAL/RULE/RESULT/IMPORT/USER/AUTH',
  action          VARCHAR(64)     NOT NULL                COMMENT '动作：CREATE/UPDATE/DELETE/IMPORT/CALC/LOGIN/EXPORT',
  biz_key         VARCHAR(128)    NULL                    COMMENT '业务主键或批次号',
  request_uri     VARCHAR(255)    NULL                    COMMENT '请求路径',
  http_method     VARCHAR(16)     NULL                    COMMENT 'HTTP方法',
  request_params  TEXT            NULL                    COMMENT '请求参数（脱敏后）',
  result_code     VARCHAR(32)     NULL                    COMMENT '结果：SUCCESS/FAIL/DENIED',
  result_msg      VARCHAR(500)    NULL                    COMMENT '结果说明/异常摘要',
  client_ip       VARCHAR(64)     NULL                    COMMENT '客户端IP',
  cost_ms         INT             NULL                    COMMENT '耗时（毫秒）',
  created_at      DATETIME        NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
  PRIMARY KEY (id),
  KEY idx_log_user_time (user_id, created_at),
  KEY idx_log_module_time (module, created_at),
  KEY idx_log_created (created_at)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci
  COMMENT = '操作日志表';

-- =============================================================
-- 脚本结束
-- =============================================================

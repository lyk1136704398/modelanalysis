-- =============================================================================
-- V2 · 运行时 / 规范化 / 管道 / 反馈 共 14 张表
--   D 运行时日志 (3): parse_request_log / parse_step_log / llm_call_log
--   E 规范化与候选 (4): normalization_rule / normalization_rule_candidate
--                       / field_norm_map / value_norm_map
--   F 管道与建模 (4): induction_job / cluster_record / outlier_record
--                    / model_template_history
--   G 反馈与审核 (3): review_feedback / slot_lookup_candidate
--                    / template_audit_log
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- D 组 · 运行时日志
-- -----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS parse_request_log (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  trace_id     VARCHAR(64)  NOT NULL,
  raw          VARCHAR(512) NOT NULL,
  normalized   VARCHAR(512) NULL,
  template_id  BIGINT UNSIGNED NULL,
  template_code VARCHAR(128) NULL,
  result_code  INT          NOT NULL DEFAULT 0,
  result_message VARCHAR(255) NULL,
  segments_json JSON        NULL,
  channel      VARCHAR(16)  NULL    COMMENT '命中通道：dict/keyword/fuzzy/vector/llm',
  total_ms     INT          NOT NULL DEFAULT 0,
  client_ip    VARCHAR(64)  NULL,
  user_id      VARCHAR(64)  NULL,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_trace (trace_id),
  KEY idx_template (template_id),
  KEY idx_created (created_at),
  KEY idx_result (result_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='解析请求日志';

CREATE TABLE IF NOT EXISTS parse_step_log (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  trace_id     VARCHAR(64)  NOT NULL,
  step         VARCHAR(32)  NOT NULL COMMENT 'L1.charset / L1.confusable / ... / L2.fuzzy / L3 / L4',
  before_text  VARCHAR(512) NULL,
  after_text   VARCHAR(512) NULL,
  hit_rules    JSON         NULL,
  payload      JSON         NULL    COMMENT '阶段附加数据，比如召回候选列表',
  cost_ms      INT          NOT NULL DEFAULT 0,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_trace_step (trace_id, step),
  KEY idx_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='解析阶段链路日志';

CREATE TABLE IF NOT EXISTS llm_call_log (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  trace_id     VARCHAR(64)  NULL,
  purpose      VARCHAR(32)  NOT NULL COMMENT 'fallback_parse / template_refine / healthcheck ...',
  model        VARCHAR(64)  NOT NULL,
  prompt_hash  VARCHAR(64)  NULL,
  prompt_excerpt VARCHAR(1024) NULL,
  response_excerpt VARCHAR(2048) NULL,
  input_tokens BIGINT       NOT NULL DEFAULT 0,
  output_tokens BIGINT      NOT NULL DEFAULT 0,
  latency_ms   INT          NOT NULL DEFAULT 0,
  status       VARCHAR(16)  NOT NULL DEFAULT 'ok' COMMENT 'ok / fail / timeout',
  err_code     VARCHAR(64)  NULL,
  err_message  VARCHAR(512) NULL,
  cost_rmb     DECIMAL(12,6) NULL,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_trace (trace_id),
  KEY idx_purpose (purpose),
  KEY idx_created (created_at),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='LLM 调用日志';

-- -----------------------------------------------------------------------------
-- E 组 · 规范化与候选
-- -----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS normalization_rule (
  id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  rule_category   VARCHAR(32)  NOT NULL COMMENT 'charset/confusable/separator/noise/segment/did_you_mean',
  rule_code       VARCHAR(64)  NOT NULL,
  pattern         VARCHAR(512) NOT NULL,
  replacement     VARCHAR(512) NULL,
  context_condition VARCHAR(255) NULL COMMENT '局部生效条件（正则）',
  scope           VARCHAR(32)  NOT NULL DEFAULT 'all' COMMENT 'all/brand:xxx/series:xxx',
  priority        INT          NOT NULL DEFAULT 100,
  is_regex        TINYINT      NOT NULL DEFAULT 1,
  preserve_case   TINYINT      NOT NULL DEFAULT 0,
  status          VARCHAR(16)  NOT NULL DEFAULT 'active' COMMENT 'active/disabled',
  remark          VARCHAR(255) NULL,
  source          VARCHAR(16)  NOT NULL DEFAULT 'manual' COMMENT 'manual/mining/feedback',
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted         TINYINT      NOT NULL DEFAULT 0,
  version         INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_rule_code (rule_code),
  KEY idx_category_priority (rule_category, priority),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='规范化规则';

CREATE TABLE IF NOT EXISTS normalization_rule_candidate (
  id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  rule_category   VARCHAR(32)  NOT NULL,
  pattern         VARCHAR(512) NOT NULL,
  replacement     VARCHAR(512) NULL,
  context_condition VARCHAR(255) NULL,
  scope           VARCHAR(32)  NOT NULL DEFAULT 'all',
  support         INT          NOT NULL DEFAULT 0,
  confidence      DECIMAL(4,3) NOT NULL DEFAULT 0.000,
  context_examples JSON        NULL,
  source          VARCHAR(16)  NOT NULL DEFAULT 'mining' COMMENT 'mining/feedback/llm',
  status          VARCHAR(16)  NOT NULL DEFAULT 'pending' COMMENT 'pending/approved/rejected',
  reviewer        VARCHAR(64)  NULL,
  reviewed_at     DATETIME     NULL,
  promoted_rule_id BIGINT UNSIGNED NULL,
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted         TINYINT      NOT NULL DEFAULT 0,
  version         INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  KEY idx_category_status (rule_category, status),
  KEY idx_support (support),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='规范化规则候选（待审核）';

CREATE TABLE IF NOT EXISTS field_norm_map (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  field_alias  VARCHAR(128) NOT NULL COMMENT '原始字段别名（用户可能写出的）',
  attr_code    VARCHAR(64)  NOT NULL COMMENT '映射到的标准字段编码',
  scope        VARCHAR(32)  NOT NULL DEFAULT 'all',
  support      INT          NOT NULL DEFAULT 0,
  confidence   DECIMAL(4,3) NOT NULL DEFAULT 1.000,
  source       VARCHAR(16)  NOT NULL DEFAULT 'manual',
  status       TINYINT      NOT NULL DEFAULT 1,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted      TINYINT      NOT NULL DEFAULT 0,
  version      INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_field_alias (field_alias, attr_code, scope),
  KEY idx_attr (attr_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='字段名同义词映射';

CREATE TABLE IF NOT EXISTS value_norm_map (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  attr_code    VARCHAR(64)  NOT NULL,
  raw_variant  VARCHAR(255) NOT NULL,
  normalized   VARCHAR(128) NOT NULL,
  scope        VARCHAR(32)  NOT NULL DEFAULT 'all',
  support      INT          NOT NULL DEFAULT 0,
  confidence   DECIMAL(4,3) NOT NULL DEFAULT 1.000,
  source       VARCHAR(16)  NOT NULL DEFAULT 'manual',
  status       TINYINT      NOT NULL DEFAULT 1,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted      TINYINT      NOT NULL DEFAULT 0,
  version      INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_value (attr_code, raw_variant, scope),
  KEY idx_normalized (attr_code, normalized)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='字段取值同义词映射';

-- -----------------------------------------------------------------------------
-- F 组 · 管道与建模
-- -----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS induction_job (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  job_code     VARCHAR(64)  NOT NULL,
  stage        VARCHAR(16)  NOT NULL COMMENT 's0/s1/s2/s3/s4/s5/s6 或 full',
  status       VARCHAR(16)  NOT NULL DEFAULT 'pending' COMMENT 'pending/running/success/failed/canceled',
  params       JSON         NULL,
  report_json  JSON         NULL    COMMENT '阶段输出 / 统计',
  progress     INT          NOT NULL DEFAULT 0 COMMENT '0~100',
  total        INT          NOT NULL DEFAULT 0,
  processed    INT          NOT NULL DEFAULT 0,
  err_message  VARCHAR(1024) NULL,
  triggered_by VARCHAR(64)  NULL,
  started_at   DATETIME     NULL,
  finished_at  DATETIME     NULL,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_job_code (job_code),
  KEY idx_stage_status (stage, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='管道作业';

CREATE TABLE IF NOT EXISTS cluster_record (
  id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  job_code        VARCHAR(64)  NOT NULL,
  cluster_id      VARCHAR(64)  NOT NULL,
  signature       VARCHAR(255) NOT NULL,
  size            INT          NOT NULL DEFAULT 0,
  brand_majority  VARCHAR(64)  NULL,
  series_majority VARCHAR(64)  NULL,
  device_majority VARCHAR(64)  NULL,
  sample_ids      JSON         NULL,
  centroid_text   VARCHAR(512) NULL,
  metrics         JSON         NULL,
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_cluster (job_code, cluster_id),
  KEY idx_size (size)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='聚类簇记录';

CREATE TABLE IF NOT EXISTS outlier_record (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  job_code     VARCHAR(64)  NULL,
  raw          VARCHAR(512) NOT NULL,
  reason       VARCHAR(64)  NOT NULL COMMENT 'duplicate/conflict/illegal/missing/abnormal_charset',
  detail       JSON         NULL,
  status       VARCHAR(16)  NOT NULL DEFAULT 'pending' COMMENT 'pending/reviewed/dropped/repaired',
  reviewer     VARCHAR(64)  NULL,
  reviewed_at  DATETIME     NULL,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_reason (reason),
  KEY idx_status (status),
  KEY idx_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='异常样本记录';

CREATE TABLE IF NOT EXISTS model_template_history (
  id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  template_id     BIGINT UNSIGNED NOT NULL,
  template_code   VARCHAR(128) NOT NULL,
  snapshot        JSON         NOT NULL COMMENT '完整模板快照',
  change_type     VARCHAR(32)  NOT NULL COMMENT 'create/update/activate/archive/rollback',
  changed_by      VARCHAR(64)  NULL,
  comment         VARCHAR(512) NULL,
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_template (template_id),
  KEY idx_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='模板版本历史';

-- -----------------------------------------------------------------------------
-- G 组 · 反馈与审核
-- -----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS review_feedback (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  trace_id      VARCHAR(64)  NULL,
  scope         VARCHAR(16)  NOT NULL COMMENT 'overall/field/template/rule/slot',
  target_type   VARCHAR(32)  NULL,
  target_id     BIGINT UNSIGNED NULL,
  field_name    VARCHAR(64)  NULL,
  expected_value VARCHAR(255) NULL,
  comment       VARCHAR(1024) NULL,
  user_id       VARCHAR(64)  NULL,
  status        VARCHAR(16)  NOT NULL DEFAULT 'pending' COMMENT 'pending/processing/resolved/wontfix',
  handled_by    VARCHAR(64)  NULL,
  handled_at    DATETIME     NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_trace (trace_id),
  KEY idx_status (status),
  KEY idx_scope (scope)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户/审核反馈';

CREATE TABLE IF NOT EXISTS slot_lookup_candidate (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  table_name    VARCHAR(64)  NOT NULL,
  context_key   VARCHAR(128) NOT NULL DEFAULT '*',
  raw_char      VARCHAR(16)  NOT NULL,
  parsed_value  VARCHAR(128) NOT NULL,
  numeric_value DECIMAL(20,4) NULL,
  unit          VARCHAR(16)  NULL,
  support       INT          NOT NULL DEFAULT 0,
  confidence    DECIMAL(4,3) NOT NULL DEFAULT 0.000,
  source        VARCHAR(16)  NOT NULL DEFAULT 'msa' COMMENT 'msa/llm/feedback/import',
  status        VARCHAR(16)  NOT NULL DEFAULT 'pending' COMMENT 'pending/approved/rejected',
  reviewer      VARCHAR(64)  NULL,
  reviewed_at   DATETIME     NULL,
  promoted_lookup_id BIGINT UNSIGNED NULL,
  remark        VARCHAR(255) NULL,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_candidate (table_name, context_key, raw_char, parsed_value),
  KEY idx_status (status),
  KEY idx_support (support)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='slot_lookup 候选（待审核）';

CREATE TABLE IF NOT EXISTS template_audit_log (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  template_id  BIGINT UNSIGNED NOT NULL,
  action       VARCHAR(32)  NOT NULL COMMENT 'create/update/submit/approve/reject/activate/archive/rollback',
  before_json  JSON         NULL,
  after_json   JSON         NULL,
  operator     VARCHAR(64)  NULL,
  comment      VARCHAR(1024) NULL,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_template (template_id),
  KEY idx_action (action),
  KEY idx_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='模板审计日志';

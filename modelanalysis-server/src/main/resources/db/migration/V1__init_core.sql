-- =============================================================================
-- V1 · 核心表：A 组（基础字典 5 张） + B 组（slot 3 张） + C 组（模板 1 张）
-- 共 9 张表
-- 字符集：utf8mb4 / utf8mb4_unicode_ci
-- 共通字段：id / created_at / updated_at / deleted / version
-- =============================================================================

SET NAMES utf8mb4;

-- -----------------------------------------------------------------------------
-- A 组 · 基础字典
-- -----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS dict_brand (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  brand_code  VARCHAR(64)  NOT NULL COMMENT '品牌唯一编码（小写）',
  brand_name_cn VARCHAR(128) NOT NULL COMMENT '中文名',
  brand_name_en VARCHAR(128) NOT NULL COMMENT '英文名',
  aliases     JSON         NULL    COMMENT '别名/常见拼写 JSON 数组',
  country     VARCHAR(32)  NULL    COMMENT '产地国家',
  remark      VARCHAR(255) NULL,
  status      TINYINT      NOT NULL DEFAULT 1 COMMENT '1启用 0停用',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted     TINYINT      NOT NULL DEFAULT 0,
  version     INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_brand_code (brand_code),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='品牌字典';

CREATE TABLE IF NOT EXISTS dict_device_type (
  id           BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  type_code    VARCHAR(64)  NOT NULL COMMENT '设备类型编码',
  type_name_cn VARCHAR(128) NOT NULL,
  type_name_en VARCHAR(128) NOT NULL,
  parent_code  VARCHAR(64)  NULL    COMMENT '父类型编码，用于二级分类',
  aliases      JSON         NULL,
  remark       VARCHAR(255) NULL,
  status       TINYINT      NOT NULL DEFAULT 1,
  created_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted      TINYINT      NOT NULL DEFAULT 0,
  version      INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_type_code (type_code),
  KEY idx_parent (parent_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='设备类型字典';

CREATE TABLE IF NOT EXISTS dict_unit (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  unit_code   VARCHAR(32)  NOT NULL COMMENT '单位标准符号',
  unit_name   VARCHAR(64)  NOT NULL,
  category    VARCHAR(32)  NOT NULL COMMENT '电流/电压/功率/频率/容量/物理量',
  base_unit   VARCHAR(32)  NULL    COMMENT '基准单位（如 kA -> A）',
  factor      DECIMAL(20,8) NULL   COMMENT '到基准单位换算系数',
  aliases     JSON         NULL,
  status      TINYINT      NOT NULL DEFAULT 1,
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted     TINYINT      NOT NULL DEFAULT 0,
  version     INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_unit_code (unit_code),
  KEY idx_category (category)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='单位字典';

CREATE TABLE IF NOT EXISTS dict_series (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  series_code   VARCHAR(64)  NOT NULL COMMENT '系列编码（如 iC65、NM1、Tmax）',
  brand_code    VARCHAR(64)  NOT NULL,
  device_type_code VARCHAR(64) NOT NULL,
  series_name_cn VARCHAR(128) NULL,
  series_name_en VARCHAR(128) NULL,
  case_sensitive TINYINT     NOT NULL DEFAULT 0 COMMENT '系列代号是否大小写敏感',
  aliases       JSON         NULL    COMMENT '常见拼写、变体',
  remark        VARCHAR(255) NULL,
  status        TINYINT      NOT NULL DEFAULT 1,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT      NOT NULL DEFAULT 0,
  version       INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_series (brand_code, series_code),
  KEY idx_brand (brand_code),
  KEY idx_device (device_type_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='系列字典';

CREATE TABLE IF NOT EXISTS dict_attribute (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  attr_code     VARCHAR(64)  NOT NULL COMMENT '字段编码（如 trip_curve / pole）',
  attr_name_cn  VARCHAR(128) NOT NULL,
  attr_name_en  VARCHAR(128) NOT NULL,
  data_type     VARCHAR(32)  NOT NULL COMMENT 'string/int/decimal/enum',
  unit_code     VARCHAR(32)  NULL,
  enum_values   JSON         NULL    COMMENT '枚举值集合',
  case_sensitive TINYINT     NOT NULL DEFAULT 0 COMMENT '解析时是否大小写敏感',
  is_required   TINYINT      NOT NULL DEFAULT 0,
  aliases       JSON         NULL    COMMENT '同义字段名',
  description   VARCHAR(512) NULL,
  status        TINYINT      NOT NULL DEFAULT 1,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT      NOT NULL DEFAULT 0,
  version       INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_attr_code (attr_code),
  KEY idx_data_type (data_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='属性/字段字典';

-- -----------------------------------------------------------------------------
-- B 组 · slot 与位组
-- -----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS slot_def (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  slot_code     VARCHAR(64)  NOT NULL COMMENT 'slot 唯一编码',
  slot_name_cn  VARCHAR(128) NOT NULL,
  slot_name_en  VARCHAR(128) NOT NULL,
  attr_code     VARCHAR(64)  NULL    COMMENT '关联到 dict_attribute',
  table_name    VARCHAR(64)  NOT NULL COMMENT 'slot_lookup 物理分区名（NM1_BREAKING / iC65_TRIP_CURVE 等）',
  extract_position JSON      NOT NULL COMMENT '抽取规则: {mode:fixed|range|delim|digit_group, ...}',
  position_group_id BIGINT UNSIGNED NULL COMMENT '若为位组，关联 position_group',
  is_required   TINYINT      NOT NULL DEFAULT 0,
  default_value VARCHAR(64)  NULL,
  remark        VARCHAR(255) NULL,
  status        TINYINT      NOT NULL DEFAULT 1,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT      NOT NULL DEFAULT 0,
  version       INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_slot_code (slot_code),
  KEY idx_table (table_name),
  KEY idx_attr (attr_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='段位定义（slot 抽取规则）';

CREATE TABLE IF NOT EXISTS slot_lookup (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  table_name    VARCHAR(64)  NOT NULL COMMENT '逻辑分区表名，配合 context_key 实现多值',
  context_key   VARCHAR(128) NOT NULL DEFAULT '*' COMMENT '上下文（如 NM1|63 / iC65|C），无上下文用 *',
  raw_char      VARCHAR(16)  NOT NULL COMMENT '原始字符或字符组',
  parsed_value  VARCHAR(128) NOT NULL,
  numeric_value DECIMAL(20,4) NULL,
  unit          VARCHAR(16)  NULL,
  confidence    DECIMAL(4,3) NOT NULL DEFAULT 1.000,
  source        VARCHAR(16)  NOT NULL DEFAULT 'manual' COMMENT 'manual/msa/llm/feedback',
  remark        VARCHAR(255) NULL,
  status        TINYINT      NOT NULL DEFAULT 1,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT      NOT NULL DEFAULT 0,
  version       INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_lookup (table_name, context_key, raw_char),
  KEY idx_table (table_name),
  KEY idx_value (parsed_value)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='段位映射主表（同字符多值通过 context_key 区分）';

CREATE TABLE IF NOT EXISTS position_group (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  group_code    VARCHAR(64)  NOT NULL,
  description   VARCHAR(255) NULL,
  min_length    INT          NOT NULL DEFAULT 1,
  max_length    INT          NOT NULL DEFAULT 4,
  position_def  JSON         NOT NULL COMMENT '逐位定义：每位对应的 table_name 与权重',
  fallback_chain JSON        NULL    COMMENT '缺位时的降级链：[group_code, ...]',
  status        TINYINT      NOT NULL DEFAULT 1,
  created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted       TINYINT      NOT NULL DEFAULT 0,
  version       INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_group_code (group_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='数字串位组定义';

-- -----------------------------------------------------------------------------
-- C 组 · 模板
-- -----------------------------------------------------------------------------

CREATE TABLE IF NOT EXISTS model_template (
  id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  template_code   VARCHAR(128) NOT NULL COMMENT '模板唯一编码，如 schneider_iC65_C_1P',
  brand_code      VARCHAR(64)  NOT NULL,
  series_code     VARCHAR(64)  NOT NULL,
  device_type_code VARCHAR(64) NOT NULL,
  template_signature VARCHAR(255) NULL COMMENT '签名串，用于 L2 召回 / 模糊匹配',
  template_struct JSON         NOT NULL COMMENT '段位结构 [{slot_code, order, ...}]',
  required_slots  JSON         NULL    COMMENT '必填 slot 列表，缺失时进入 partial 模式',
  example_inputs  JSON         NULL    COMMENT '样例输入 5 条',
  status          VARCHAR(16)  NOT NULL DEFAULT 'draft' COMMENT 'draft/pending_review/active/archived',
  gray_ratio      DECIMAL(4,3) NOT NULL DEFAULT 0.000 COMMENT '灰度流量 0~1',
  source          VARCHAR(16)  NOT NULL DEFAULT 'manual' COMMENT 'manual/msa/llm',
  source_cluster_id BIGINT UNSIGNED NULL,
  support         INT          NOT NULL DEFAULT 0 COMMENT '聚类样本数',
  confidence      DECIMAL(4,3) NOT NULL DEFAULT 1.000,
  remark          VARCHAR(512) NULL,
  created_by      VARCHAR(64)  NULL,
  created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  deleted         TINYINT      NOT NULL DEFAULT 0,
  version         INT          NOT NULL DEFAULT 0,
  PRIMARY KEY (id),
  UNIQUE KEY uk_template_code (template_code),
  KEY idx_brand_status (brand_code, status),
  KEY idx_series (series_code),
  KEY idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='型号模板';

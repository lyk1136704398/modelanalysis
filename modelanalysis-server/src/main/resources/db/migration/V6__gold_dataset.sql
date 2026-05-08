-- ===========================================================================
-- D 组：金标数据集（gold dataset）
--
-- 用途：
-- 1) 真实业务样本入库 → 作为端到端解析对账的 ground truth
-- 2) 跑批解析 → 写回 parse_result_json + parse_diff_json + parse_status
-- 3) 按系列分组统计 → 量化每个模板的覆盖率提升
-- 4) 失败样本 → 一键跳到模板管理 / slot_lookup 待办
--
-- 注意：此表不参与 dict_* / slot_lookup / model_template 的字典体系，
--       仅用于度量与回归测试，避免脏数据污染生产字典。
-- ===========================================================================

CREATE TABLE IF NOT EXISTS gold_dataset (
  id                  BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  source_file         VARCHAR(255) NOT NULL                 COMMENT '来源文件名（如 微型断路器-1000.xlsx）',
  row_no              INT          NOT NULL                 COMMENT '原表行号（1-based，便于对回原表）',

  -- ===== 输入与原始字段（来自 xlsx）=====
  material_name       VARCHAR(255) NULL                     COMMENT '物料名称（如 微型断路器、小型断路器(C9)）',
  model_code          VARCHAR(255) NOT NULL                 COMMENT '型号规格 / model code（解析输入 ★）',

  -- ===== 金标 slot（来自 xlsx 已被人工分解的列）=====
  series_label        VARCHAR(64)  NULL COMMENT '金标 · 系列',
  breaking_label      VARCHAR(64)  NULL COMMENT '金标 · 额定短路分断能力',
  frame_current_label VARCHAR(64)  NULL COMMENT '金标 · 壳架电流',
  poles_label         VARCHAR(32)  NULL COMMENT '金标 · 极数',
  current_label       VARCHAR(32)  NULL COMMENT '金标 · 额定电流',
  voltage_label       VARCHAR(64)  NULL COMMENT '金标 · 额定电压等级（多为空）',
  curve_label         VARCHAR(32)  NULL COMMENT '金标 · 瞬时脱扣特性曲线（多为空）',
  rcd_poles_label     VARCHAR(32)  NULL COMMENT '金标 · 剩余电流保护模块极数（多为空）',

  -- ===== 整理后金标 slot 字典 =====
  gold_slots_json     JSON         NULL COMMENT '整理后的金标 slot 字典（key=slot_name, value=parsed_value）',

  -- ===== 推断信息（解析期写入）=====
  brand_hint          VARCHAR(64)  NULL COMMENT '通过 series→brand 映射推断出的品牌',

  -- ===== 解析结果与对账 =====
  parse_status        VARCHAR(32)  NOT NULL DEFAULT 'pending'
                                   COMMENT '解析状态：pending|parsed|partial|failed|mismatch|manual_fixed',
  parse_template_code VARCHAR(64)  NULL COMMENT '匹配到的模板 code',
  parse_confidence    DECIMAL(5,3) NULL COMMENT '解析置信度（0-1）',
  parse_result_json   JSON         NULL COMMENT '最近一次解析的完整输出',
  parse_diff_json     JSON         NULL COMMENT '与金标的字段级 diff（match/mismatch/missing/extra）',
  parse_error         VARCHAR(512) NULL COMMENT '解析失败时的错误摘要',
  parse_at            DATETIME     NULL COMMENT '最近一次解析时间',

  -- ===== 时间戳 =====
  created_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at          DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,

  PRIMARY KEY (id),
  UNIQUE KEY uk_source_row (source_file, row_no),
  KEY idx_series  (series_label),
  KEY idx_status  (parse_status),
  KEY idx_template (parse_template_code),
  KEY idx_model   (model_code(64))
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_unicode_ci
  COMMENT = '金标数据集（gold dataset）— 解析对账与回归测试';

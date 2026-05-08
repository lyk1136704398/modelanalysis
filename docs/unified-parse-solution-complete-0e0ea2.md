# 型号解析系统 v3 — 完整整合方案（库设计 + 数据样例 + 工具链）

单一方案同时交付**运行时系统（L0~L4 五层流水线）**、**构建期工具链（5 阶段自动规则生成管道）**、**完整数据库 DDL（MySQL 5.7 兼容）** 和**贯穿全流程的真实数据样例**，目标用 5 万条既有结构化数据驱动自动建模，人工只需审核 100~500 个 YAML，即可承接多变的用户输入并给出字段级置信度 + 证据链。

---

## 0 · 总览

### 0.1 双轨架构（运行时 + 构建期）

```
┌─────────────────────────────────────────────────────────────────┐
│                    构建期（工具链，离线）                         │
│  5 万条(model,fields) → 分簇 → 字段归一化 → MSA模板归纳          │
│                      → LLM精化 → 回归+增强 → 装配资产           │
└─────────────────────┬───────────────────────────────────────────┘
                      │ 装配
                      ▼
┌─────────────────────────────────────────────────────────────────┐
│                    运行时(解析服务, 在线)                         │
│  L0 API → L1 规范化 → L2 四通道召回 → L3 段位token+上下文查表    │
│         → L4 验证聚合+证据链 → 返回结果                          │
│                      ↑ ↓                                        │
│                   反馈闭环                                        │
└─────────────────────────────────────────────────────────────────┘
```

### 0.2 核心技术决策

| 维度 | 选型 | 理由 |
|:---|:---|:---|
| 数据库 | **MySQL 5.7.18+** | 兼容现有项目，JSON 5.7.8+ 可用 |
| 缓存 | **Redis 7** | 热数据、LLM 结果缓存、权重索引 |
| 向量库 | **Faiss 本地** | MySQL 5.7 无向量支持，Faiss 成熟稳定 |
| LLM | **本地 Qwen2.5-7B + vLLM** | 数据不出域；云端 API 作备选 |
| 向量模型 | **`BAAI/bge-small-zh-v1.5`** | CPU 友好、中英文通用 |
| 结构化输出 | **`outlines`** | LLM JSON schema 强约束 |
| 模糊匹配 | `rapidfuzz` + `pyahocorasick` | 编辑距离、AC 自动机 |
| 服务框架 | FastAPI + Uvicorn + SQLAlchemy | 异步、生态成熟 |

### 0.3 关键能力对照

| 能力 | 实现方式 |
|:---|:---|
| 解决"同字符多值"（`S@63=15kA` vs `S@100=30kA`） | 段位 token + 复合 key 查表（`slot_lookup`） |
| 数字串逐位解析（`3300` = 极+脱扣+附件+特殊） | 锚点驱动 + 位模板（`slot_def.extract_position`） |
| 容忍变形输入 | L1 规范化 + L2 四通道召回 + LLM 兜底 |
| 字段级置信度 + 证据链 | 每 slot 打分 + 来源标记（`parse_log.slot_results`） |
| 从 5 万条自动生成规则 | 5 阶段管道（MSA + LLM + 数据增强） |
| **类别→属性→值 三级本体建模** | **`category_attribute` + `attribute_allowed_value`，用于校验/LLM 填值/离群检测** |
| 越用越准 | 审核反馈回写向量库/权重/模板统计 |

---

## 1 · 数据库设计（MySQL 5.7 兼容）

### 1.1 表结构总览（19 张表，6 组）

| 组 | 表 | 用途 |
|:---|:---|:---|
| **A 基础字典与本体** | `manufacturer` | 厂商 |
| | `device_type` | 设备类型（类别） |
| | `unit_dict` | 单位 |
| | `series` | 系列（含同义词） |
| | `attribute_dict` | 标准属性（全局） |
| | `category_attribute` | **★类别↔属性 关联（本体）** |
| | `attribute_allowed_value` | **★属性取值本体（enum/range/regex）** |
| **B 模板与规则** | `model_template` | 型号模板主表 |
| | `slot_def` | slot 定义 |
| | `slot_lookup` | 段位上下文查表 |
| **C 规范化** | `field_norm_map` | 字段名归一化 |
| | `value_norm_map` | 值归一化 |
| | `normalization_rule` | 规范化规则 |
| **D 关键字** | `keyword_index` | 关键字倒排 |
| **E 运行日志** | `parse_log` | 解析日志 |
| | `review_feedback` | 人审反馈 |
| | `history_record` | 历史库元数据 |
| | `llm_call_log` | LLM 调用记录 |
| **F 工具链** | `induction_job` | 管道任务 |
| | `outlier_record` | 离群数据 |

### 1.2 建库约定

```sql
CREATE DATABASE IF NOT EXISTS model_parse_v3
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_general_ci;

USE model_parse_v3;

SET sql_mode = 'STRICT_TRANS_TABLES,NO_ZERO_DATE,NO_ZERO_IN_DATE,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION';
```

**通用字段**：所有表 `id BIGINT UNSIGNED AUTO_INCREMENT PK`，时间字段统一 `TIMESTAMP`，逻辑删除 `is_active TINYINT(1) DEFAULT 1`。

---

### 1.3 A 组 · 基础字典与本体

#### A1 · `manufacturer` 厂商字典

```sql
CREATE TABLE manufacturer (
  id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  code        VARCHAR(32)  NOT NULL,
  name_cn     VARCHAR(64)  NOT NULL,
  name_en     VARCHAR(64),
  aliases     JSON         COMMENT '["CHINT","正泰电器",...]',
  country     VARCHAR(16),
  weight      DECIMAL(4,2) DEFAULT 8.00,
  description TEXT,
  is_active   TINYINT(1)   DEFAULT 1,
  created_at  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
  updated_at  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_code (code),
  KEY idx_name_cn (name_cn)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='厂商字典';
```

**数据样例**：

| id | code | name_cn | aliases | weight |
|:---|:---|:---|:---|:---|
| 1 | CHINT | 正泰 | `["正泰电器","CHINT","正泰集团","chint"]` | 8.00 |
| 2 | SCHNEIDER | 施耐德 | `["施耐德电气","Schneider","SCHNEIDER","SE"]` | 8.00 |
| 3 | ABB | ABB | `["ABB","abb","ABB集团"]` | 8.00 |
| 4 | DELIXI | 德力西 | `["德力西电气","DELIXI"]` | 7.50 |
| 5 | CSK | 常熟开关 | `["常熟","常开","CSK"]` | 7.50 |

#### A2 · `device_type` 设备类型字典

```sql
CREATE TABLE device_type (
  id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  code        VARCHAR(64)  NOT NULL,
  name_cn     VARCHAR(64)  NOT NULL,
  name_en     VARCHAR(64),
  parent_code VARCHAR(64),
  keywords    JSON         COMMENT '["塑壳","断路器","MCCB"]',
  weight      DECIMAL(4,2) DEFAULT 7.00,
  description TEXT,
  is_active   TINYINT(1)   DEFAULT 1,
  created_at  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
  updated_at  TIMESTAMP    DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_code (code),
  KEY idx_parent (parent_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='设备类型字典';
```

**数据样例**：

| code | name_cn | parent_code | keywords |
|:---|:---|:---|:---|
| LV_CIRCUIT_BREAKER | 塑壳断路器 | CIRCUIT_BREAKER | `["塑壳","断路器","MCCB","moulded case"]` |
| MINI_CIRCUIT_BREAKER | 微型断路器 | CIRCUIT_BREAKER | `["微型断路器","MCB","小型断路器"]` |
| AIR_CIRCUIT_BREAKER | 框架断路器 | CIRCUIT_BREAKER | `["框架","空气","ACB","万能式"]` |
| DRY_TRANSFORMER | 干式变压器 | TRANSFORMER | `["干变","干式","SCB","SG","环氧树脂"]` |
| OIL_TRANSFORMER | 油浸变压器 | TRANSFORMER | `["油变","油浸","S11","S13","S15"]` |

#### A3 · `unit_dict` 单位字典

```sql
CREATE TABLE unit_dict (
  id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  code           VARCHAR(32)  NOT NULL,
  symbol         VARCHAR(16)  NOT NULL,
  name_cn        VARCHAR(32),
  quantity       VARCHAR(32)  COMMENT 'current/voltage/power',
  aliases        JSON,
  scale_to_base  DECIMAL(18,6),
  base_unit_code VARCHAR(32),
  is_active      TINYINT(1)   DEFAULT 1,
  UNIQUE KEY uk_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='单位字典';
```

**数据样例**：

| code | symbol | quantity | aliases | scale_to_base | base |
|:---|:---|:---|:---|:---|:---|
| A | A | current | `["A","安","安培"]` | 1 | A |
| KA | kA | current | `["kA","KA","千安"]` | 1000 | A |
| V | V | voltage | `["V","伏","伏特"]` | 1 | V |
| KV | kV | voltage | `["kV","KV","千伏"]` | 1000 | V |
| KW | kW | power | `["kW","KW","千瓦"]` | 1000 | W |
| VA | VA | apparent_power | `["VA","伏安"]` | 1 | VA |
| P | P | pole_count | `["P","极","相"]` | 1 | P |

#### A4 · `series` 系列字典

```sql
CREATE TABLE series (
  id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  code            VARCHAR(64) NOT NULL,
  name            VARCHAR(64) NOT NULL,
  manufacturer_id BIGINT UNSIGNED,
  device_type_id  BIGINT UNSIGNED,
  external_sid    VARCHAR(64) COMMENT '电小二sid',
  synonyms        JSON        COMMENT '["NM1","正泰塑壳"]',
  prefix_patterns JSON        COMMENT '["NM1","NM1-","NM1/"]',
  weight          DECIMAL(4,2) DEFAULT 9.00,
  description     TEXT,
  is_active       TINYINT(1)  DEFAULT 1,
  created_at      TIMESTAMP   DEFAULT CURRENT_TIMESTAMP,
  updated_at      TIMESTAMP   DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_code (code),
  KEY idx_mfg (manufacturer_id),
  KEY idx_ext_sid (external_sid)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系列字典';
```

**数据样例**：

| code | name | manufacturer_id | external_sid | synonyms | prefix_patterns |
|:---|:---|:---|:---|:---|:---|
| CHINT_NM1 | NM1 | 1 | 1234 | `["NM1","正泰NM1","正泰塑壳"]` | `["NM1","NM1-","NM1/"]` |
| SCHNEIDER_NSX | NSX | 2 | 5678 | `["NSX","ComPacT NSX"]` | `["NSX"]` |
| ABB_TMAX | T系列 | 3 | 9012 | `["TMax","T系列"]` | `["T1","T2","T3","T4","T5","T6","T7"]` |
| CHINT_SCB | SCB | 1 | 3456 | `["SCB","干式变压器"]` | `["SCB"]` |

#### A5 · `attribute_dict` 标准属性字典

```sql
CREATE TABLE attribute_dict (
  id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  code            VARCHAR(64) NOT NULL,
  name_cn         VARCHAR(64) NOT NULL,
  name_en         VARCHAR(64),
  data_type       VARCHAR(16) NOT NULL COMMENT 'int/float/string/enum',
  default_unit_id BIGINT UNSIGNED,
  description     TEXT,
  is_active       TINYINT(1)  DEFAULT 1,
  UNIQUE KEY uk_code (code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='标准属性（全局，类别关联走 category_attribute）';
```

**说明**：`attribute_dict` 现在是**全局属性表**（去掉了 `device_type_id` 弱关联），每个属性只是纯定义；某属性属于哪个类别、是否必填、有哪些取值，全部由 A6/A7 管理。

**数据样例**：

| code | name_cn | data_type | default_unit |
|:---|:---|:---|:---|
| frame_current | 壳架电流 | int | A |
| breaking_capacity | 分断能力 | float | kA |
| pole_count | 极数 | enum | P |
| trip_type | 脱扣类型 | enum | — |
| trip_current | 整定电流 | int | A |
| accessory | 附件 | enum | — |
| feature_letter | 后缀特征字母 | enum | — |
| rated_capacity | 额定容量 | int | VA |

#### A6 · `category_attribute` 类别↔属性 关联（本体）

```sql
CREATE TABLE category_attribute (
  id                BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  device_type_id    BIGINT UNSIGNED NOT NULL COMMENT '类别（device_type.id）',
  attribute_code    VARCHAR(64)     NOT NULL COMMENT '对应 attribute_dict.code',
  is_required       TINYINT(1) DEFAULT 0 COMMENT '该类别下是否必填',
  display_order     INT DEFAULT 0 COMMENT '展示顺序',
  default_value     VARCHAR(128)  COMMENT '该类别下的默认值',
  default_unit_code VARCHAR(32)   COMMENT '该类别下的默认单位（覆盖全局默认）',
  weight            DECIMAL(4,2) DEFAULT 1.00 COMMENT '属性在该类别下的重要度（打分用）',
  description       TEXT          COMMENT '在此类别下的特殊说明',
  is_active         TINYINT(1) DEFAULT 1,
  created_at        TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at        TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_dev_attr (device_type_id, attribute_code),
  KEY idx_attr (attribute_code),
  KEY idx_dev_active (device_type_id, is_active)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='类别-属性关联（本体）';
```

**数据样例（`LV_CIRCUIT_BREAKER` 类别下的 7 个属性）**：

| device_type | attribute_code | is_required | display_order | default_unit | weight | description |
|:---|:---|:---|:---|:---|:---|:---|
| LV_CIRCUIT_BREAKER | frame_current | 1 | 1 | A | 9.00 | 必填，表征容量上限 |
| LV_CIRCUIT_BREAKER | breaking_capacity | 1 | 2 | KA | 8.00 | 必填，字符级编码（S/H/E） |
| LV_CIRCUIT_BREAKER | pole_count | 1 | 3 | P | 7.00 | 必填 |
| LV_CIRCUIT_BREAKER | trip_type | 0 | 4 | — | 6.00 | 可选 |
| LV_CIRCUIT_BREAKER | trip_current | 1 | 5 | A | 5.00 | 必填 |
| LV_CIRCUIT_BREAKER | accessory | 0 | 6 | — | 4.00 | 可选 |
| LV_CIRCUIT_BREAKER | feature_letter | 0 | 7 | — | 3.00 | 可选（如 G=隔离型） |

**`DRY_TRANSFORMER` 类别下的属性**（对比展示，属性集完全不同）：

| device_type | attribute_code | is_required | default_unit | description |
|:---|:---|:---|:---|:---|
| DRY_TRANSFORMER | rated_capacity | 1 | VA | 额定容量 |
| DRY_TRANSFORMER | primary_voltage | 1 | KV | 一次电压 |
| DRY_TRANSFORMER | secondary_voltage | 1 | V | 二次电压 |
| DRY_TRANSFORMER | connection_group | 0 | — | 联结组别（Dyn11 等） |
| DRY_TRANSFORMER | insulation_grade | 0 | — | 绝缘等级 |

#### A7 · `attribute_allowed_value` 属性取值本体 ★核心★

```sql
CREATE TABLE attribute_allowed_value (
  id                BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  attribute_code    VARCHAR(64)  NOT NULL,
  device_type_id    BIGINT UNSIGNED COMMENT '空=全类别通用，非空=该类别专属',
  value_kind        VARCHAR(16)  NOT NULL COMMENT 'enum/range/regex',
  standard_value    VARCHAR(128) COMMENT 'enum 时填',
  numeric_value     DECIMAL(18,4),
  unit_code         VARCHAR(32),
  range_min         DECIMAL(18,4) COMMENT 'range 时下界',
  range_max         DECIMAL(18,4) COMMENT 'range 时上界',
  range_step        DECIMAL(18,4) COMMENT 'range 时步长（可空=连续）',
  range_enum_subset JSON          COMMENT 'range+典型离散值 [10,16,...,6300]',
  regex_pattern     VARCHAR(256)  COMMENT 'regex 时模式',
  description       VARCHAR(256),
  is_preferred      TINYINT(1) DEFAULT 0 COMMENT '是否首选值（高频）',
  sample_count      INT        DEFAULT 0 COMMENT '归纳时样本数',
  source            VARCHAR(32) DEFAULT 'manual' COMMENT 'manual/induced/llm',
  is_active         TINYINT(1) DEFAULT 1,
  created_at        TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at        TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_attr (attribute_code),
  KEY idx_attr_dev (attribute_code, device_type_id),
  KEY idx_kind (value_kind)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='属性取值本体';
```

**数据样例（`LV_CIRCUIT_BREAKER` 类别下各属性的允许值）**：

**enum — 极数 `pole_count`**：

| attribute | device_type | value_kind | standard_value | numeric | unit | is_preferred |
|:---|:---|:---|:---|:---|:---|:---|
| pole_count | LV_CB | enum | 1P | 1 | P | 0 |
| pole_count | LV_CB | enum | 2P | 2 | P | 0 |
| pole_count | LV_CB | enum | 3P | 3 | P | 1 |
| pole_count | LV_CB | enum | 4P | 4 | P | 1 |

**enum — 脱扣类型 `trip_type`**：

| attribute | device_type | value_kind | standard_value |
|:---|:---|:---|:---|
| trip_type | LV_CB | enum | 热磁式 |
| trip_type | LV_CB | enum | 电子式 |

**enum — 附件 `accessory`**：

| attribute | device_type | value_kind | standard_value |
|:---|:---|:---|:---|
| accessory | LV_CB | enum | 无附件 |
| accessory | LV_CB | enum | 分励脱扣 |
| accessory | LV_CB | enum | 欠压脱扣 |
| accessory | LV_CB | enum | 辅助触头 |
| accessory | LV_CB | enum | 报警触头 |

**enum — 后缀特征 `feature_letter`**：

| attribute | device_type | value_kind | standard_value | description |
|:---|:---|:---|:---|:---|
| feature_letter | LV_CB | enum | 隔离型 | G |
| feature_letter | LV_CB | enum | 交流型 | J |
| feature_letter | LV_CB | enum | 直流型 | Z |

**range — 壳架电流 `frame_current`**：

| attribute | device_type | value_kind | range_min | range_max | unit | range_enum_subset |
|:---|:---|:---|:---|:---|:---|:---|
| frame_current | LV_CB | range | 10 | 6300 | A | `[10,16,20,25,32,40,50,63,80,100,125,160,200,225,250,315,400,500,630,800,1000,1250,1600,2000,2500,3200,4000,5000,6300]` |

**range — 分断能力 `breaking_capacity`**：

| attribute | device_type | value_kind | range_min | range_max | unit | range_enum_subset |
|:---|:---|:---|:---|:---|:---|:---|
| breaking_capacity | LV_CB | range | 3 | 150 | KA | `[3,6,10,15,20,25,30,35,36,50,65,85,100,150]` |

**range — 整定电流 `trip_current`**：

| attribute | device_type | value_kind | range_min | range_max | unit |
|:---|:---|:---|:---|:---|:---|
| trip_current | LV_CB | range | 1 | 6300 | A |

**三级本体概念图**：

```
类别 (device_type)
└── LV_CIRCUIT_BREAKER
    ├── 属性 (category_attribute)
    │   ├── frame_current [required] →
    │   │   └── 取值 (attribute_allowed_value)
    │   │       └── range[10..6300] ∩ {10,16,20,...,6300}
    │   ├── breaking_capacity [required] →
    │   │   └── range[3..150] ∩ {3,6,10,15,20,25,30,35,50,...}
    │   ├── pole_count [required] →
    │   │   └── enum {1P, 2P, 3P, 4P}
    │   ├── trip_type →
    │   │   └── enum {热磁式, 电子式}
    │   ├── trip_current [required] →
    │   │   └── range[1..6300]
    │   ├── accessory →
    │   │   └── enum {无附件, 分励脱扣, 欠压脱扣, 辅助触头, 报警触头}
    │   └── feature_letter →
    │       └── enum {隔离型(G), 交流型(J), 直流型(Z)}
```

**与 `slot_lookup` 的分工**（零冲突）：

| 表 | 职责 |
|:---|:---|
| `attribute_allowed_value` | **类别级本体**：LV_CB 的 breaking_capacity 可取哪些值（全集） |
| `slot_lookup` | **上下文解码**：给定 series=NM1, frame=63, 字符 S → 具体值 15kA |

`slot_lookup.parsed_value` 必须是 `attribute_allowed_value[device_type=LV_CB, attribute=breaking_capacity]` 的**子集**（工具链自动校验，不一致则报 `outlier_record`）。

---

### 1.4 B 组 · 模板与规则（方案核心）

#### B1 · `model_template` 型号模板主表

```sql
CREATE TABLE model_template (
  id                BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  template_id       VARCHAR(64)  NOT NULL,
  name              VARCHAR(128) NOT NULL,
  series_id         BIGINT UNSIGNED NOT NULL,
  match_pattern     VARCHAR(512) NOT NULL COMMENT '模板匹配粗正则',
  anchors           JSON         NOT NULL COMMENT '[{name,pattern}]',
  priority          INT          DEFAULT 50,
  confidence        DECIMAL(4,3) DEFAULT 1.000,
  induced_from_job  BIGINT UNSIGNED,
  regression_accuracy DECIMAL(4,3),
  sample_count      INT,
  example_inputs    JSON,
  notes             TEXT,
  is_active         TINYINT(1) DEFAULT 1,
  is_approved       TINYINT(1) DEFAULT 0,
  created_at        TIMESTAMP  DEFAULT CURRENT_TIMESTAMP,
  updated_at        TIMESTAMP  DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_template_id (template_id),
  KEY idx_series (series_id),
  KEY idx_active_approved (is_active, is_approved)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='模板主表';
```

**数据样例（1 条）**：

```
id: 101
template_id: CHINT_NM1_V1
name: 正泰 NM1 塑壳断路器主模板
series_id: 1 (CHINT_NM1)
match_pattern: ^NM1[\s\-]?\d{2,4}[A-Z](?:\s*/\s*\d{4})?(?:\s+\d+A)?(?:\s+[A-Z])?$
anchors:
  [{"name":"series_anchor","pattern":"^NM1"},
   {"name":"slash_anchor","pattern":"/"},
   {"name":"trip_anchor","pattern":"\\d+A\\b"},
   {"name":"suffix_anchor","pattern":"[A-Z]$"}]
priority: 90
confidence: 0.950
regression_accuracy: 0.984
sample_count: 487
example_inputs: ["NM1-63S/3300 10A G","NM1-100H/3300 50A","NM1-400S/3300 250A"]
is_approved: 1
```

#### B2 · `slot_def` slot 定义

```sql
CREATE TABLE slot_def (
  id               BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  template_id      BIGINT UNSIGNED NOT NULL,
  slot_name        VARCHAR(64)  NOT NULL,
  attribute_code   VARCHAR(64),
  slot_order       INT          NOT NULL DEFAULT 0,
  extract_pattern  VARCHAR(256),
  extract_position VARCHAR(64)  COMMENT '/[1] 表示 / 后第1位',
  from_anchor      VARCHAR(64),
  between_anchors  JSON,
  value_type       VARCHAR(16) DEFAULT 'str' COMMENT 'str/int/float/lookup',
  unit_code        VARCHAR(32),
  lookup_table     VARCHAR(64),
  lookup_context   JSON         COMMENT '["series","frame"]',
  weight           DECIMAL(4,2) DEFAULT 1.00,
  is_required      TINYINT(1) DEFAULT 0,
  default_value    VARCHAR(128),
  default_source   VARCHAR(32),
  description      TEXT,
  is_active        TINYINT(1) DEFAULT 1,
  KEY idx_template (template_id),
  KEY idx_attr (attribute_code),
  KEY idx_tmpl_order (template_id, slot_order)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='slot定义';
```

**数据样例**（`CHINT_NM1_V1` 模板的 9 个 slot）：

| slot_name | attr_code | order | extract | extract_pos | from_anchor | value_type | lookup_table | lookup_context | weight | req |
|:---|:---|:---|:---|:---|:---|:---|:---|:---|:---|:---|
| series | — | 0 | `^NM1` | — | series_anchor | str | — | — | 10 | 1 |
| frame | frame_current | 1 | `\d{2,4}` | — | series_anchor | int | — | — | 9 | 1 |
| grade | breaking_capacity | 2 | `[A-Z]` | — | series_anchor | lookup | NM1_BREAKING | `["series","frame"]` | 8 | 1 |
| pole_code | pole_count | 3 | — | `/[1]` | slash_anchor | lookup | NM1_POLE | `["series"]` | 7 | 0 |
| trip_code | trip_type | 4 | — | `/[2]` | slash_anchor | lookup | NM1_TRIP_TYPE | `["series"]` | 6 | 0 |
| acc_code | accessory | 5 | — | `/[3]` | slash_anchor | lookup | NM1_ACCESSORY | `["series"]` | 4 | 0 |
| special_code | special | 6 | — | `/[4]` | slash_anchor | lookup | NM1_SPECIAL | `["series"]` | 3 | 0 |
| trip_current | trip_current | 7 | `\d+` | — | trip_anchor | int | — | — | 5 | 0 |
| feature | feature_letter | 8 | `[A-Z]` | — | suffix_anchor | lookup | NM1_SUFFIX | `["series"]` | 3 | 0 |

#### B3 · `slot_lookup` 段位上下文查表 ★方案核心★

```sql
CREATE TABLE slot_lookup (
  id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  table_name     VARCHAR(64)  NOT NULL,
  context_key    VARCHAR(256) NOT NULL COMMENT '复合key, 如 NM1|63',
  raw_char       VARCHAR(32)  NOT NULL,
  parsed_value   VARCHAR(128),
  numeric_value  DECIMAL(18,4),
  unit_code      VARCHAR(32),
  description    VARCHAR(256),
  aliases        JSON,
  confidence     DECIMAL(4,3) DEFAULT 1.000,
  sample_count   INT          DEFAULT 0,
  induced_from_job BIGINT UNSIGNED,
  is_active      TINYINT(1) DEFAULT 1,
  created_at     TIMESTAMP  DEFAULT CURRENT_TIMESTAMP,
  updated_at     TIMESTAMP  DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_table_ctx_raw (table_name, context_key, raw_char),
  KEY idx_table (table_name),
  KEY idx_table_ctx (table_name, context_key)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='段位上下文查表';
```

**数据样例（`NM1_BREAKING`——解决 S@63 vs S@100 的核心）**：

| table_name | context_key | raw_char | parsed_value | numeric_value | unit_code | description |
|:---|:---|:---|:---|:---|:---|:---|
| NM1_BREAKING | `NM1\|63` | S | 15 | 15.00 | KA | NM1-63 标准型 15kA |
| NM1_BREAKING | `NM1\|63` | H | 30 | 30.00 | KA | NM1-63 高分断 30kA |
| NM1_BREAKING | `NM1\|100` | S | 30 | 30.00 | KA | NM1-100 标准型 30kA |
| NM1_BREAKING | `NM1\|100` | H | 50 | 50.00 | KA | NM1-100 高分断 50kA |
| NM1_BREAKING | `NM1\|100` | E | 85 | 85.00 | KA | NM1-100 超高分断 85kA |
| NM1_BREAKING | `NM1\|225` | S | 30 | 30.00 | KA | NM1-225 标准型 30kA |
| NM1_BREAKING | `NM1\|400` | S | 35 | 35.00 | KA | NM1-400 标准型 35kA |
| NM1_BREAKING | `NM1\|400` | H | 50 | 50.00 | KA | NM1-400 高分断 50kA |
| NM1_BREAKING | `NM1\|400` | E | 85 | 85.00 | KA | NM1-400 超高分断 85kA |
| NM1_BREAKING | `NM1\|630` | S | 35 | 35.00 | KA | NM1-630 标准型 35kA |
| NM1_BREAKING | `NM1\|1250` | S | 40 | 40.00 | KA | NM1-1250 标准型 40kA |

**`NM1_POLE`**：

| context_key | raw_char | parsed_value |
|:---|:---|:---|
| NM1 | 1 | 1P 单极 |
| NM1 | 2 | 2P 双极 |
| NM1 | 3 | 3P 三极 |
| NM1 | 4 | 4P 四极 |

**`NM1_TRIP_TYPE`**：

| context_key | raw_char | parsed_value |
|:---|:---|:---|
| NM1 | 2 | 热磁式 |
| NM1 | 3 | 电子式 |

**`NM1_SUFFIX`**：

| context_key | raw_char | parsed_value |
|:---|:---|:---|
| NM1 | G | 隔离型 |
| NM1 | J | 交流型 |
| NM1 | Z | 直流型 |

---

### 1.5 C 组 · 规范化

#### C1 · `field_norm_map` 字段名归一化

```sql
CREATE TABLE field_norm_map (
  id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  standard_code VARCHAR(64)  NOT NULL COMMENT '对应 attribute_dict.code',
  alias         VARCHAR(128) NOT NULL,
  alias_lang    VARCHAR(8)   DEFAULT 'zh',
  confidence    DECIMAL(4,3) DEFAULT 1.000,
  sample_count  INT          DEFAULT 0,
  source        VARCHAR(32)  DEFAULT 'manual' COMMENT 'manual/induced/llm',
  is_active     TINYINT(1)   DEFAULT 1,
  created_at    TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_std_alias (standard_code, alias),
  KEY idx_alias (alias)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='字段名归一化';
```

**数据样例**：

| standard_code | alias | lang | confidence | source |
|:---|:---|:---|:---|:---|
| breaking_capacity | 分断能力 | zh | 1.000 | manual |
| breaking_capacity | 分断容量 | zh | 0.980 | induced |
| breaking_capacity | Icu | en | 1.000 | manual |
| breaking_capacity | 额定分断 | zh | 0.960 | induced |
| frame_current | 壳架电流 | zh | 1.000 | manual |
| frame_current | 壳架 | zh | 0.900 | induced |
| frame_current | frame | en | 1.000 | manual |
| pole_count | 极数 | zh | 1.000 | manual |
| pole_count | 相数 | zh | 0.850 | induced |

#### C2 · `value_norm_map` 值归一化

```sql
CREATE TABLE value_norm_map (
  id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  attribute_code VARCHAR(64)  NOT NULL,
  standard_value VARCHAR(128) NOT NULL,
  numeric_value  DECIMAL(18,4),
  unit_code      VARCHAR(32),
  alias          VARCHAR(128) NOT NULL,
  confidence     DECIMAL(4,3) DEFAULT 1.000,
  sample_count   INT          DEFAULT 0,
  source         VARCHAR(32)  DEFAULT 'manual',
  is_active      TINYINT(1)   DEFAULT 1,
  UNIQUE KEY uk_attr_alias (attribute_code, alias),
  KEY idx_attr_std (attribute_code, standard_value)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='值归一化';
```

**数据样例**：

| attribute_code | standard_value | numeric_value | unit_code | alias | source |
|:---|:---|:---|:---|:---|:---|
| pole_count | 3 | 3 | P | 3P | manual |
| pole_count | 3 | 3 | P | 三极 | manual |
| pole_count | 3 | 3 | P | 三相 | manual |
| pole_count | 3 | 3 | P | 3极 | induced |
| pole_count | 3 | 3 | P | three-pole | manual |
| breaking_capacity | 50kA | 50.00 | KA | 50kA | manual |
| breaking_capacity | 50kA | 50.00 | KA | 50千安 | manual |
| breaking_capacity | 50kA | 50.00 | KA | 50000A | induced |
| breaking_capacity | 50kA | 50.00 | KA | 50 | induced |

#### C3 · `normalization_rule` 规范化规则

```sql
CREATE TABLE normalization_rule (
  id            BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  rule_category VARCHAR(32)  NOT NULL COMMENT 'confusable_char/separator/did_you_mean/noise_word/case',
  rule_code     VARCHAR(64)  NOT NULL,
  rule_name     VARCHAR(128),
  pattern       VARCHAR(256),
  replacement   VARCHAR(256),
  context_condition VARCHAR(256),
  scope         VARCHAR(32)  DEFAULT 'all' COMMENT 'all/manual_input/ocr',
  priority      INT          DEFAULT 50,
  example_from  VARCHAR(128),
  example_to    VARCHAR(128),
  description   TEXT,
  is_active     TINYINT(1)   DEFAULT 1,
  UNIQUE KEY uk_cat_code (rule_category, rule_code),
  KEY idx_category (rule_category),
  KEY idx_scope (scope)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='规范化规则';
```

**数据样例**：

| category | rule_code | pattern | replacement | context_condition | scope | example_from → to |
|:---|:---|:---|:---|:---|:---|:---|
| case | upper_all | `[a-z]` | `\U$0` | — | all | `nm1-63s` → `NM1-63S` |
| confusable_char | I_to_1 | `I` | `1` | `(?<=[A-Z])I(?=\d)` | all | `NMI-63S` → `NM1-63S` |
| confusable_char | O_to_0 | `O` | `0` | `(?<=\d)O` | all | `33OO` → `3300` |
| confusable_char | B_to_8 | `B` | `8` | `(?<=\d)B(?=\d)` | ocr | `1B5` → `185` |
| separator | normalize_dash | `[\-_～]+` | `-` | — | all | `NM1_63S` → `NM1-63S` |
| separator | normalize_slash | `[\\|／]+` | `/` | — | all | `NM1\3300` → `NM1/3300` |
| separator | collapse_space | `\s+` | ` ` | — | all | `NM1  63S` → `NM1 63S` |
| noise_word | drop_quantifier | `[×xX*]\s*\d+\s*(只\|台\|件\|PC)` | `` | — | all | `NM1-63S x 10 只` → `NM1-63S` |
| noise_word | drop_specs | `\d+V\s*\d+Hz` | `` | — | all | `NM1-63S 400V 50Hz` → `NM1-63S` |
| did_you_mean | NXS_to_NSX | `NXS` | `NSX` | — | all | `NXS400N` → `NSX400N` |

---

### 1.6 D 组 · 关键字权重

#### D1 · `keyword_index` 关键字倒排索引

```sql
CREATE TABLE keyword_index (
  id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  keyword      VARCHAR(128) NOT NULL,
  keyword_type VARCHAR(32)  NOT NULL COMMENT 'prefix/brand/device_type/parameter/suffix',
  weight       DECIMAL(4,2) DEFAULT 5.00,
  frequency    INT          DEFAULT 0,
  hit_rate     DECIMAL(4,3) DEFAULT 0.000,
  associated_manufacturers JSON,
  associated_device_types  JSON,
  associated_series        JSON,
  associated_templates     JSON,
  description  TEXT,
  is_active    TINYINT(1) DEFAULT 1,
  created_at   TIMESTAMP  DEFAULT CURRENT_TIMESTAMP,
  updated_at   TIMESTAMP  DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_keyword_type (keyword, keyword_type),
  KEY idx_keyword (keyword),
  KEY idx_type_weight (keyword_type, weight)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='关键字倒排';
```

**数据样例**：

| keyword | keyword_type | weight | associated_manufacturers | associated_templates |
|:---|:---|:---|:---|:---|
| NM1 | prefix | 10.00 | `[1]` | `[101]` |
| NSX | prefix | 10.00 | `[2]` | `[201,202]` |
| 正泰 | brand | 8.00 | `[1]` | `[101,102,103]` |
| CHINT | brand | 8.00 | `[1]` | `[101,102,103]` |
| 施耐德 | brand | 8.00 | `[2]` | `[201,202,203]` |
| 塑壳断路器 | device_type | 7.00 | NULL | `[101,201,301]` |
| MCCB | device_type | 7.00 | NULL | `[101,201,301]` |
| A | parameter | 5.00 | NULL | NULL |
| kA | parameter | 5.00 | NULL | NULL |
| 三极 | parameter | 4.00 | NULL | NULL |

---

### 1.7 E 组 · 运行日志

#### E1 · `parse_log` 解析日志（核心证据存档）

```sql
CREATE TABLE parse_log (
  id                 BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  trace_id           VARCHAR(64)  NOT NULL,
  input_raw          VARCHAR(1024) NOT NULL,
  input_normalized   VARCHAR(1024),
  normalization_steps JSON,
  matched_template_id BIGINT UNSIGNED,
  channels_used      JSON COMMENT '["keyword","fuzzy","vector","llm"]',
  channel_scores     JSON,
  slot_results       JSON COMMENT 'slot级完整结果+证据',
  normalized_model   VARCHAR(256),
  structured_params  JSON,
  conflicts          JSON,
  overall_score      DECIMAL(4,3),
  confidence_level   VARCHAR(16)  COMMENT 'HIGH/MEDIUM/LOW',
  need_review        TINYINT(1) DEFAULT 0,
  review_level       VARCHAR(8)   COMMENT 'P0/P1/P2/P3',
  review_hints       JSON,
  llm_called         TINYINT(1) DEFAULT 0,
  llm_cached         TINYINT(1) DEFAULT 0,
  cache_hit          TINYINT(1) DEFAULT 0,
  parse_time_ms      INT,
  error_message      TEXT,
  created_at         TIMESTAMP  DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_trace (trace_id),
  KEY idx_template (matched_template_id),
  KEY idx_score (overall_score),
  KEY idx_review (need_review, review_level),
  KEY idx_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='解析日志';
```

**数据样例（1 条完整日志）**：

```json
{
  "trace_id": "20260424-160001-a3b9c2",
  "input_raw": "正泰 NMI-63s/33OO 10a g 塑壳断路器",
  "input_normalized": "正泰 NM1-63S/3300 10A G 塑壳断路器",
  "normalization_steps": [
    { "step": "case_upper",     "from": "63s",  "to": "63S" },
    { "step": "confusable_I_1", "from": "NMI",  "to": "NM1" },
    { "step": "confusable_O_0", "from": "33OO", "to": "3300" },
    { "step": "case_upper",     "from": "10a g","to": "10A G" }
  ],
  "matched_template_id": 101,
  "channels_used": ["keyword","fuzzy"],
  "channel_scores": { "keyword": 0.95, "fuzzy": 0.92, "vector": 0.88, "llm": null },
  "slot_results": {
    "series":    { "value":"NM1","score":1.00,"source":"template",
                   "evidence":["keyword NM1 命中 w=10","模板 CHINT_NM1_V1 匹配"] },
    "frame":     { "value":63,"unit":"A","score":1.00,"source":"template" },
    "grade":     { "raw":"S","value":15,"unit":"kA","score":1.00,"source":"template",
                   "lookup":{"table":"NM1_BREAKING","key":"NM1|63","hit":true} },
    "pole_code": { "raw":"3","value":"3P","score":1.00,"source":"template" },
    "trip_code": { "raw":"3","value":"电子式","score":0.90,"source":"template" },
    "acc_code":  { "raw":"0","value":"无附件","score":1.00,"source":"template" },
    "special_code": { "raw":"0","value":"无特殊","score":1.00,"source":"template" },
    "trip_current": { "value":10,"unit":"A","score":1.00,"source":"template" },
    "feature":   { "raw":"G","value":"隔离型","score":0.90,"source":"template" }
  },
  "normalized_model": "NM1-63S/3300 10A G",
  "structured_params": {
    "manufacturer":"CHINT","device_type":"LV_CIRCUIT_BREAKER",
    "series":"NM1","frame_current":"63A","breaking_capacity":"15kA",
    "pole_count":3,"trip_current":"10A","feature":"隔离型"
  },
  "conflicts": [],
  "overall_score": 0.960,
  "confidence_level": "HIGH",
  "need_review": 0,
  "review_level": "P3",
  "parse_time_ms": 34,
  "llm_called": 0
}
```

#### E2 · `review_feedback` 人审反馈

```sql
CREATE TABLE review_feedback (
  id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  trace_id       VARCHAR(64)  NOT NULL,
  parse_log_id   BIGINT UNSIGNED,
  reviewer       VARCHAR(64),
  verdict        VARCHAR(16) NOT NULL COMMENT 'correct/wrong/partial',
  corrections    JSON,
  reviewer_notes TEXT,
  applied_to_history TINYINT(1) DEFAULT 0,
  applied_to_lookup  TINYINT(1) DEFAULT 0,
  applied_to_keyword TINYINT(1) DEFAULT 0,
  created_at     TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  KEY idx_trace (trace_id),
  KEY idx_verdict (verdict)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='人审反馈';
```

**数据样例**：

| trace_id | verdict | corrections | reviewer_notes |
|:---|:---|:---|:---|
| `20260424-160001-a3b9c2` | correct | NULL | — |
| `20260424-160002-x1y2z3` | partial | `{"trip_current":{"was":"10A","correct":"100A"}}` | 描述里是 100A，模板漏读 |
| `20260424-160003-q7w8e9` | wrong | `{"template":{"was":"CHINT_NM1_V1","correct":"CHINT_NM10_V1"}}` | 该型号是 NM10 不是 NM1 |

#### E3 · `history_record` 历史库元数据（Faiss 外部索引）

```sql
CREATE TABLE history_record (
  id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  faiss_vector_id BIGINT UNSIGNED NOT NULL,
  input_raw       VARCHAR(1024) NOT NULL,
  input_normalized VARCHAR(1024),
  normalized_model VARCHAR(256),
  template_id     BIGINT UNSIGNED,
  structured_params JSON,
  source          VARCHAR(32) DEFAULT 'review' COMMENT 'review/augmented/manual_import',
  confidence      DECIMAL(4,3),
  hit_count       INT DEFAULT 0,
  created_at      TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  UNIQUE KEY uk_faiss (faiss_vector_id),
  KEY idx_template (template_id),
  KEY idx_model (normalized_model)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='历史库元数据';
```

**数据样例**：

| faiss_vector_id | input_raw | normalized_model | template_id | source |
|:---|:---|:---|:---|:---|
| 10001 | `NM1-63S/3300 10A G` | NM1-63S/3300 10A G | 101 | manual_import |
| 10002 | `正泰 nm1 63s/3300 10A g` | NM1-63S/3300 10A G | 101 | augmented |
| 10003 | `NM1-63S/3300 10A G 塑壳断路器` | NM1-63S/3300 10A G | 101 | review |

#### E4 · `llm_call_log` LLM 调用日志

```sql
CREATE TABLE llm_call_log (
  id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  trace_id       VARCHAR(64),
  call_purpose   VARCHAR(32) NOT NULL COMMENT 'runtime_fallback/induction_enrich',
  input_hash     CHAR(32)    NOT NULL,
  input_text     TEXT,
  prompt_template VARCHAR(64),
  model_name     VARCHAR(64),
  response_text  TEXT,
  response_parsed JSON,
  tokens_input   INT,
  tokens_output  INT,
  latency_ms     INT,
  cost_rmb       DECIMAL(10,4),
  cache_hit      TINYINT(1) DEFAULT 0,
  error_message  TEXT,
  created_at     TIMESTAMP  DEFAULT CURRENT_TIMESTAMP,
  KEY idx_hash (input_hash),
  KEY idx_trace (trace_id),
  KEY idx_purpose (call_purpose),
  KEY idx_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='LLM调用日志';
```

---

### 1.8 F 组 · 工具链

#### F1 · `induction_job` 管道任务记录

```sql
CREATE TABLE induction_job (
  id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  job_type     VARCHAR(32) NOT NULL COMMENT 'full/incremental/single_sid',
  status       VARCHAR(16) NOT NULL DEFAULT 'pending',
  input_source VARCHAR(256),
  input_count  INT,
  stage1_clusters INT,
  stage2_field_norm_count INT,
  stage2_value_norm_count INT,
  stage3_templates_count INT,
  stage3_lookup_rows INT,
  stage4_llm_calls INT,
  stage5_regression_accuracy DECIMAL(4,3),
  augmented_count INT,
  approved_count INT DEFAULT 0,
  rejected_count INT DEFAULT 0,
  started_at   TIMESTAMP NULL,
  finished_at  TIMESTAMP NULL,
  error_message TEXT,
  config       JSON,
  summary_report JSON,
  created_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  KEY idx_status (status),
  KEY idx_type (job_type)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='归纳任务';
```

#### F2 · `outlier_record` 离群数据

```sql
CREATE TABLE outlier_record (
  id               BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  induction_job_id BIGINT UNSIGNED,
  source_record_id VARCHAR(128),
  input_raw        VARCHAR(1024),
  series_id        BIGINT UNSIGNED,
  outlier_type     VARCHAR(32) COMMENT 'pattern_mismatch/value_outlier/field_missing/lookup_conflict',
  expected         JSON,
  actual           JSON,
  severity         VARCHAR(8) DEFAULT 'medium',
  review_status    VARCHAR(16) DEFAULT 'pending',
  reviewer_notes   TEXT,
  created_at       TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  KEY idx_job (induction_job_id),
  KEY idx_severity (severity),
  KEY idx_status (review_status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='离群数据';
```

**数据样例**：

| job_id | input_raw | outlier_type | expected | actual | severity |
|:---|:---|:---|:---|:---|:---|
| 1 | `NM1-63S/3300 10A G` | value_outlier | `{"breaking":"15kA"}` | `{"breaking":"14kA"}` | low |
| 1 | `NM1-125S/3300 32A` | pattern_mismatch | frame∈`{63,100,225,400,630,800,1250}` | `frame=125` | high |
| 1 | `NM1S/3300 10A` | field_missing | frame必填 | frame=NULL | medium |

---

### 1.9 Redis 键设计

| Key 模式 | 值类型 | TTL | 用途 |
|:---|:---|:---|:---|
| `km:keyword_idx:v1` | String(JSON) | 1h | 关键字倒排全量缓存 |
| `km:template:{template_id}` | Hash | 1h | 单模板详情 |
| `km:slot_lookup:{table}:{ctx_key}` | Hash | 24h | 查表热数据 |
| `km:parse_cache:{md5(input)}` | String(JSON) | 7d | 解析结果缓存 |
| `km:llm_cache:{md5(input)}` | String(JSON) | 30d | LLM 结果缓存 |
| `km:field_norm_all:v1` | String(JSON) | 24h | 字段归一化全表 |
| `km:value_norm:{attr_code}` | Hash | 24h | 按属性聚合的值归一化 |
| `km:did_you_mean:v1` | String(JSON) | 24h | DYM 字典 |
| `km:rate_limit:llm:{date}` | Counter | 86400s | LLM 日配额 |

### 1.10 Faiss 索引设计

```
index_history_vectors/
├── index.faiss           # IndexIVFFlat, dim=512(bge-small-zh), nlist=100
├── id_mapping.json       # faiss_vector_id → history_record.id
└── meta.yaml             # 向量模型版本、索引构建时间
```

- **向量化**：`bge-small-zh-v1.5` 对 `input_normalized + 结构化参数关键字` 生成 512 维向量
- **检索**：Top-K=10，相似度阈值 0.85
- **更新**：审核通过的 `review_feedback` 增量写入；每周整理重建

---

## 2 · 运行时五层流水线

```
L0  API 接入    POST /parse → FastAPI
L1  规范化      7 步（normalization_rule 驱动）
L2  候选召回    四通道并行（keyword_index + 模糊 + Faiss + LLM）
L3  段位解析    model_template + slot_def + slot_lookup
L4  验证聚合    多候选投票 + 描述交叉验证 + 字段级置信度
```

### 2.1 L1 规范化（7 步，读 `normalization_rule`）

| 步骤 | 处理 | 示例 |
|:---|:---|:---|
| ① 字符归一 | 全/半角、Unicode NFKC、大小写 | `ＮＭ１-63s` → `NM1-63S` |
| ② 形近字纠错 | 按 context 条件纠正 | `NMI-63S/33OO` → `NM1-63S/3300` |
| ③ 分隔符归一 | `/-_、 .` 归一 | `NM1_63S` → `NM1-63S` |
| ④ 中英段分离 | `{cn_desc, model_str, param}` 分流 | `正泰 NM1-63S 断路器 10A` → 三段 |
| ⑤ 噪声剥离 | 量词/规格说明 | `NM1-63S × 10只` → `NM1-63S` |
| ⑥ Did-you-mean | 字典最近邻 | `NXS400N` → `NSX400N` |
| ⑦ 无分隔符切分 | Trie 最大匹配 | `NM163S3300` → `NM1 63 S 3300` |

### 2.2 L2 四通道召回

| 通道 | 实现 | 数据源 | 触发 |
|:---|:---|:---|:---|
| A 关键字加权 | AC 自动机扫 token 流 | `keyword_index` | 始终 |
| B 模糊模板 | N-gram + 编辑距离 | `model_template.match_pattern` | 始终 |
| C 向量检索 | Faiss IVFFlat Top-10 | `history_record` + `index.faiss` | 始终 |
| D LLM 兜底 | Qwen2.5-7B + outlines | Prompt 模板 | A/B/C 最高分 < 0.6 |

合成：每通道 Top-3 → 去重合并打分 → 选 Top-5 送 L3

### 2.3 L3 段位解析

1. 按 `slot_def.slot_order` 升序解析每个 slot
2. 根据 `from_anchor` / `between_anchors` / `extract_position` / `extract_pattern` 提取 raw
3. `value_type=lookup` 时：拼 `context_key` = `lookup_context` 各 slot 值用 `|` 连接 → 查 `slot_lookup`
4. 前置 slot 结果入上下文栈，供后置 slot 使用

### 2.4 L4 验证聚合

- **多候选投票**：N 个候选模板逐 slot 比对，计算 `agreement`
- **描述交叉验证**：描述段独立解析出的字段 vs slot 值
- **字段级打分**：
  ```
  slot_score = base × source_factor × agreement_factor × context_penalty
  overall   = Σ(weight×score)/Σ(weight) − Σ(conflict_penalty)
  ```
- **属性值本体校验**：对每个解析出的 slot 值查 `attribute_allowed_value`——
  - 值不在 enum 集合内 → 标记 `out_of_enum` 冲突，slot_score × 0.5
  - range 类型超 [min,max] → 标记 `out_of_range` 冲突，slot_score × 0.3
  - range 类型在范围内但不在 `range_enum_subset` → `rare_value` 警告，slot_score × 0.9
  - 缺失 `is_required=1` 属性 → 标记 `missing_required`，触发 P1 复核
- **复核分级**：P0(<0.5)/P1(<0.7)/P2(<0.85)/P3(≥0.85)

---

## 3 · 端到端 Walkthrough（真实库数据）

**输入**：`正泰 NMI-63s/33OO 10a g 塑壳断路器`

### Step 1 · L1 规范化（查 `normalization_rule`）

| 步骤 | 命中规则 | 结果 |
|:---|:---|:---|
| case.upper_all | 3 处 | `63s`→`63S`, `10a`→`10A`, `g`→`G` |
| confusable.I_to_1 | 命中 `(?<=[A-Z])I(?=\d)` | `NMI`→`NM1` |
| confusable.O_to_0 | 命中 `(?<=\d)O` | `33OO`→`3300` |
| separator.collapse_space | 命中 | 多空格合一 |

输出：`正泰 NM1-63S/3300 10A G 塑壳断路器`

### Step 2 · L2 四通道（查 `keyword_index` + Faiss）

**通道 A（关键字）**：
- `NM1`(prefix,w=10) → templates=`[101]`
- `正泰`(brand,w=8) → templates=`[101,102,103]`
- `塑壳断路器`(device_type,w=7) → templates=`[101,201,301]`
- 合成：template_101 总分 = (10+8+7)/25 = **0.95**

**通道 B（模糊）**：template_101 `match_pattern` 精确匹配 → **1.00**

**通道 C（Faiss）**：Top-1 `history_record.id=10001` 相似度 **0.98** → template_101

**通道 D**：A/B/C 最高 0.98 > 0.6，不触发

### Step 3 · L3 段位解析（查 `slot_def` + `slot_lookup`）

| slot | 锚点定位 | 提取 raw | 查表 key | 命中值 | score |
|:---|:---|:---|:---|:---|:---|
| series | series_anchor | `NM1` | — | NM1 | 1.00 |
| frame | series_anchor 后 | `63` | — | 63 A | 1.00 |
| grade | series_anchor 后 | `S` | `NM1_BREAKING` (key=`NM1\|63`) | **15 kA** ★ | 1.00 |
| pole_code | slash_anchor 位 1 | `3` | `NM1_POLE` (key=`NM1`) | 3P 三极 | 1.00 |
| trip_code | slash_anchor 位 2 | `3` | `NM1_TRIP_TYPE` | 电子式 | 0.90 |
| acc_code | slash_anchor 位 3 | `0` | `NM1_ACCESSORY` | 无附件 | 1.00 |
| special_code | slash_anchor 位 4 | `0` | `NM1_SPECIAL` | 无特殊 | 1.00 |
| trip_current | trip_anchor | `10` | — | 10 A | 1.00 |
| feature | suffix_anchor | `G` | `NM1_SUFFIX` (key=`NM1`) | 隔离型 | 0.90 |

★ 核心体现：同样是字符 `S`，如果 frame 是 `100` 查出就是 30kA、400 就是 35kA——复合 key 零特判。

### Step 3.5 · 属性值本体校验（查 `category_attribute` + `attribute_allowed_value`）

先查 `category_attribute[device_type=LV_CIRCUIT_BREAKER]` 得到应填属性集 `{frame_current, breaking_capacity, pole_count, trip_type, trip_current, accessory, feature_letter}`，再逐属性校验：

| slot→attr | value | 查 `attribute_allowed_value` | 命中 | 评价 |
|:---|:---|:---|:---|:---|
| frame→frame_current | 63 A | range[10,6300] ∩ enum_subset 含 63 | ✓ | 合法 + 典型值 |
| grade→breaking_capacity | 15 kA | range[3,150] ∩ enum_subset 含 15 | ✓ | 合法 + 典型值 |
| pole_code→pole_count | 3P | enum `{1P,2P,3P,4P}` | ✓ | 合法 |
| trip_code→trip_type | 电子式 | enum `{热磁式,电子式}` | ✓ | 合法 |
| trip_current→trip_current | 10 A | range[1,6300] | ✓ | 合法 |
| acc_code→accessory | 无附件 | enum 含 | ✓ | 合法 |
| feature→feature_letter | 隔离型 | enum 含 | ✓ | 合法 |

必填属性全部到位；所有值均命中本体。**本体校验通过 → 不降分**。

**反例**：若解析出 `breaking_capacity=14kA`，range_enum_subset 不含 14 但在 [3,150] 内 → `rare_value` 警告，`slot_score × 0.9`，同时写入 `outlier_record` 供后续人审决定是否补入本体。

### Step 4 · L4 验证聚合

- 描述段 `塑壳断路器` ↔ `device_type=LV_CIRCUIT_BREAKER` ✓
- 描述段 `正泰` ↔ `manufacturer=CHINT` ✓
- 无冲突
- `overall_score` = Σ(weight×score)/Σ(weight) = **0.960**
- `confidence_level` = HIGH、`need_review` = 0

### Step 5 · 写入 `parse_log`

见 §1.7 E1 的 JSON 数据样例——完整证据链可追溯。

---

## 4 · 构建期工具链（5 阶段管道）

**输入**：5 万条 `(model_raw, fields)` + 既有字典（`\\172.16.2.236\wangni2017`）
**输出**：模板、`slot_lookup`、`field_norm_map`、`value_norm_map`、Faiss 向量库、LLM few-shot、`outlier_record`

### 4.1 各阶段对应的表写入

| 阶段 | 写入表 | 核心逻辑 |
|:---|:---|:---|
| S1 分簇 | `induction_job.stage1_clusters` | 按 `series.external_sid` + 字符签名二次分簇 |
| S2 归一化+本体 | `field_norm_map`、`value_norm_map`、**`category_attribute`**、**`attribute_allowed_value`** | 三重聚类生成别名；按 `(device_type, attribute)` 聚合 5 万条样本的值分布，自动生成 `enum`（频次 ≥3 的离散值）、`range`（数值型 min/max + enum_subset）；对数值字段用分位点过滤长尾离群 |
| S3 模板归纳 | `model_template`、`slot_def`、`slot_lookup` | MSA 序列对齐找常量/变量位 → 变量位×字段分布匹配 → `slot_lookup` 从分布统计生成 |
| S4 LLM 精化 | `model_template.description`、`slot_def.description`、`llm_call_log` | 每模板 1 次 LLM，补 slot 中文名、默认值、边界情况 |
| S5 回归+增强 | `model_template.regression_accuracy`、`history_record`（augmented）、`outlier_record` | 反解 5 万条、派生 100 万变形、离群报告 |

### 4.2 回应担心：5 万条"太规则"怎么办？

**数据增强规则**（从 1 条规整派生 10~20 条变形）：

| 增强类别 | 示例 |
|:---|:---|
| 大小写 | `NM1-63S/3300` → `nm1-63s/3300`、`Nm1-63S/3300` |
| 分隔符 | `NM1-63S/3300 10A` → `NM163S/3300 10A`、`NM1 63S 3300 10A`、`NM1/63S/3300/10A` |
| 形近字逆扰 | `NM1-63S/3300` → `NMI-63S/3300`、`NM1-63S/33OO` |
| 顺序换 | `NM1-63S/3300 10A G` → `10A G NM1-63S/3300`、`G NM1-63S/3300 10A` |
| 字段删 | `NM1-63S/3300 10A G` → `NM1-63S/3300`、`NM1-63S` |
| 冗余加 | `NM1-63S/3300 10A G` → `正泰 NM1-63S/3300 10A G 塑壳断路器 400V 50Hz` |
| 同义词 | 用 `series.synonyms` 替换系列别名 |

5 万 → 100 万增强集，分别喂给 L2 通道 B（N-gram 索引）、通道 C（Faiss 历史库）、通道 D（LLM few-shot）、回归测试——**等效覆盖 100 万变形输入**，而原 5 万条规整数据天然是"已标注训练集"。

### 4.3 一键运行

```bash
# 全量（首次）
python tools/rule_induction/pipeline.py \
  --source \\172.16.2.236\wangni2017 \
  --mode full --llm qwen-7b-local \
  --output-job-id auto

# 增量
python tools/rule_induction/pipeline.py \
  --source /path/to/new_data.jsonl \
  --mode incremental --base-job-id 1
```

### 4.4 运行时长（5 万条）

| 阶段 | 时长 |
|:---|:---|
| S1 分簇 | 5 min |
| S2 归一化 | 20 min |
| S3 MSA 归纳 | 1~2 h |
| S4 LLM 精化 | 2 h（本地）/ 30 min（云 API） |
| S5 回归+增强 | 1.5 h |
| **合计** | **5~6 h 一键跑完** |

### 4.5 人审工作量

| 审核对象 | 数量 | 单条时间 | 合计 |
|:---|:---|:---|:---|
| 模板骨架（低置信） | ~100 | 3 min | 5 h |
| 模板骨架（中置信） | ~200 | 1 min | 3.3 h |
| 字段归一化分歧 | ~50 | 2 min | 1.6 h |
| 值归一化分歧 | ~100 | 1 min | 1.6 h |
| 离群数据 | ~200 | 30 s | 1.6 h |
| 回归失败样本 | ~500 | 30 s | 4 h |
| **总计** | — | — | **~17 h ≈ 2~3 人天** |

通过 Streamlit UI 批量过审，不改代码只改 `is_approved`。

---

## 5 · API 设计

### 5.1 运行时接口

```yaml
POST /api/v1/parse
  body:
    input: string
    options:
      explain: bool
      use_llm: bool
      top_k_alternatives: int
  response: { ... 见 §1.7 E1 完整结构 ... }

POST /api/v1/parse/batch
  body: { inputs: [string], callback_url: string? }

GET  /api/v1/parse/explain/{trace_id}
  response: 从 parse_log 返回完整证据

POST /api/v1/feedback/review
  body: { trace_id, verdict, corrections?, notes? }
```

### 5.2 管理接口

```yaml
# 模板管理
GET    /api/v1/admin/templates?series_id=&is_approved=
POST   /api/v1/admin/templates
PUT    /api/v1/admin/templates/{template_id}
POST   /api/v1/admin/templates/{id}/approve
POST   /api/v1/admin/templates/reload

# 查表管理
GET    /api/v1/admin/lookup/{table_name}
POST   /api/v1/admin/lookup/{table_name}/rows

# 规范化规则
GET    /api/v1/admin/norm-rules?category=
POST   /api/v1/admin/norm-rules

# 工具链
POST   /api/v1/admin/induction/run
GET    /api/v1/admin/induction/{job_id}
GET    /api/v1/admin/induction/{job_id}/outliers

# 监控
GET    /api/v1/stats/daily
GET    /api/v1/stats/channels
GET    /api/v1/stats/llm-usage
GET    /api/v1/stats/confidence-dist
```

---

## 6 · 落地路线图（3 阶段 · 总 8 周）

### 阶段一 · 基础框架（W1~W2）

| 周 | 任务 | 产出 |
|:---|:---|:---|
| W1 | 17 张表 DDL 建库 + 基础字典（A 组）导入 + FastAPI 脚手架 | 可建库、基础字典可读 |
| W2 | L1 规范化 + L3 段位解析（纯规则）+ 人工录入 10 个主流模板 | 10 模板跑通标准输入 |

### 阶段二 · 自动规则生成（W3~W5）

| 周 | 任务 | 产出 |
|:---|:---|:---|
| W3 | S1 分簇 + S2 字段/值归一化 | `field_norm_map`、`value_norm_map` 全量 |
| W4 | S3 MSA 模板归纳 + S4 LLM 精化 | 500 模板 + `slot_lookup` 入库 |
| W5 | S5 回归+增强 + Streamlit 人审 UI | 审核完毕，运行时可用 |

### 阶段三 · 多通道召回与生产化（W6~W8）

| 周 | 任务 | 产出 |
|:---|:---|:---|
| W6 | L2 通道 B 模糊召回 + 通道 C Faiss 历史库 + 锚点驱动 | 乱序/错字支持，500 条测试 |
| W7 | L2 通道 D LLM 兜底 + 反馈闭环（`review_feedback` 驱动） | 未知型号兜底 >80% |
| W8 | 性能优化（缓存命中 >85%、P99<100ms 非 LLM 路径）+ 监控告警 + 灰度发布 | 生产就绪 |

### 数据资产建设（W1~W8 同步）

| 资产 | 起步量 | 担当 |
|:---|:---|:---|
| 基础字典（A 组） | 30 厂商 / 50 设备类型 / 20 单位 / 100 系列 / 50 属性 | 架构组 |
| 型号模板 | W5 末 500 个（全自动生成+审核） | 管道 |
| 段位字典 | W5 末 200+ 表（自动生成） | 管道 |
| 规范化规则 | W1 末 30 条（手写种子）→ W5 末 100 条 | 架构组 |
| 测试用例 | W1 末 100 条 → W8 末 2000 条 | QA + 管道 |
| 历史向量库 | W5 末 5 万条预灌 + 100 万增强 | 管道 |

---

## 7 · 硬件基线（MVP 单节点）

| 组件 | CPU | 内存 | GPU | 备注 |
|:---|:---|:---|:---|:---|
| Parse Engine (FastAPI) | 4 核 | 4 GB | — | 主逻辑无状态 |
| MySQL 5.7 | 2 核 | 4 GB | — | 规则/模板/日志 |
| Redis 7 | 1 核 | 2 GB | — | 热缓存 |
| Faiss (内嵌 Engine) | 2 核 | 2 GB | — | 索引 50 万~100 万条 |
| Qwen2.5-7B (vLLM) | 8 核 | 32 GB | 1×24GB | 仅低置信兜底；不部署则走云 API |

---

## 8 · 关键验收指标

| 指标 | 目标 | 验收方式 |
|:---|:---|:---|
| 标准输入识别率 | ≥98% | 200 条标准型号 |
| 变形输入识别率 | ≥90% | 200 条变形（大小写/错字/乱序） |
| 极端乱写识别率 | ≥75% | 200 条极端样本 |
| 未知型号 LLM 兜底率 | ≥80% | 100 条全新型号 |
| 字段级置信度校准误差 | ≤10% | 高置信段实际准确率 ∈ [0.9, 1.0] |
| P99 延迟（非 LLM） | ≤100ms | 压测 |
| P99 延迟（LLM 路径） | ≤3s | 压测 |
| LLM 触发率 | ≤15% | 生产监控 |
| 缓存命中率 | ≥85% | 生产监控 |
| 工具链回归准确率 | ≥95% | S5 阶段自动报告 |

---

## 9 · 相比旧方案的关键差异

| 维度 | 旧方案 | 新方案 v3 |
|:---|:---|:---|
| 召回策略 | 单路径（前缀表 + 整串正则） | **四通道并行 + LLM 兜底** |
| 变形容忍 | 纯正则，稍变即挂 | **L1 七步规范化 + 模糊匹配 + LLM** |
| 字符多值 | 一字符一值 | **上下文复合 key 查表** |
| 数字串逐位 | 不支持 | **位模板 + 锚点驱动** |
| 字段乱序 | 依赖绝对正则 | **锚点相对定位** |
| 字段残缺 | 整体失败 | **降级链：邻近插值/描述补全/LLM 补全/复核** |
| 置信度 | 整体标量 | **字段级 + 通道级 + 整体** |
| 证据链 | 无 | **全链路可追溯（`parse_log.slot_results`）** |
| 新增型号 | 改 SQL + 改代码 | **YAML 模板热加载 + 字典扩展** |
| 规则来源 | 人工写正则 | **5 万条自动归纳 500 模板 + 人审 100~500 个** |
| 学习能力 | 无 | **`review_feedback` 反哺向量库/权重/模板统计** |
| 未知型号 | 失败 | **LLM 兜底 + 可固化为模板** |
| 类别-属性-值本体 | 无，属性散落在正则里 | **三级本体（A6+A7）驱动校验/LLM/归纳** |
| 离群值检测 | 无 | **A7 `range_enum_subset` 自动识别 `14kA`、`125A` 这类非标值** |

---

## 10 · 风险与应对

| 风险 | 影响 | 应对 |
|:---|:---|:---|
| LLM 输出不稳定 | 兜底结果漂移 | `outlines` JSON schema 强约束 + `llm_call_log.response_parsed` 缓存 |
| 模板爆炸 | 维护成本高 | `model_template` 命中统计淘汰 + 相似度检查防冗余 |
| 四通道分歧大 | 置信度低、复核多 | 初期接受高复核率，靠 `review_feedback` 闭环收敛 |
| 历史向量库冷启动慢 | 前 2 周通道 C 效果弱 | S5 阶段预灌 5 万条 + 100 万增强 |
| 形近字规则误杀 | 纠正方向错误 | `normalization_rule.context_condition` 严格约束；纠正不直接替换，作候选 |
| LLM 成本 | 云端 API 可能超预算 | 优先本地 Qwen；`km:rate_limit:llm` 配额告警；强缓存 30 天 |
| 段位字典不全 | 查表 MISS 频发 | `outlier_record` 自动标红；审核反馈补 `slot_lookup` |
| MySQL 5.7 限制 | 无 CTE/窗口函数/JSON_TABLE | 复杂聚合改走应用层 Python；已用 `ANY_VALUE()` 绕过 `ONLY_FULL_GROUP_BY` |
| `varchar(256)` 索引长度 | `utf8mb4` 超长 | 开启 `innodb_large_prefix` + DYNAMIC 行格式 |

---

## 11 · 需你拍板的关键决策

1. **LLM 选型**：本地 Qwen2.5-7B（需 24GB GPU，数据不出域）vs 云 API（起步快但数据外发）
2. **模板起步**：自动管道全跑（500 模板横扫）vs 聚焦断路器先打透再扩
3. **审核强度**：overall<0.85 全强制人审 vs <0.7 强制 / [0.7,0.85] 抽样
4. **数据访问**：网络路径 `\\172.16.2.236\wangni2017` 直读 vs 复制到项目 `data/` 目录
5. **预审 UI**：Streamlit 我来实现 vs 你们前端团队另行开发
6. **表前缀**：是否需要统一前缀（如 `mp_` 即 model_parse）避免与现有库冲突

---

## 12 · 文件交付清单（实现阶段）

```
parse_mode_v3/
├── database/
│   ├── init.sql                 # A-F 六组 19 张表 DDL
│   ├── seed_dicts.sql           # A1-A5 基础字典初始数据
│   ├── seed_ontology.sql        # A6-A7 类别-属性-值本体种子
│   └── migrations/              # 后续 schema 演进
├── core/
│   ├── engine.py                # L0-L4 主编排
│   ├── normalizer.py            # L1 规范化
│   ├── channels/
│   │   ├── keyword.py           # 通道 A
│   │   ├── fuzzy.py             # 通道 B
│   │   ├── vector.py            # 通道 C（Faiss）
│   │   └── llm.py               # 通道 D
│   ├── slot_resolver.py         # L3 段位解析
│   ├── aggregator.py            # L4 验证聚合
│   └── confidence.py            # 置信度模型
├── api/
│   ├── parse.py                 # /parse
│   ├── feedback.py              # /feedback
│   └── admin.py                 # 管理接口
├── tools/
│   └── rule_induction/
│       ├── stage1_clustering.py
│       ├── stage2_field_normalizer.py
│       ├── stage3_template_inducer.py
│       ├── stage4_llm_enricher.py
│       ├── stage5_validator.py
│       ├── augmentation/
│       ├── review_ui/           # Streamlit
│       └── pipeline.py
├── models/                      # SQLAlchemy ORM
├── config/
├── tests/
│   ├── fixtures/                # 测试用例
│   └── e2e/
├── docker-compose.yml
├── requirements.txt
└── README.md
```

---

## 13 · 确认后的下一步

确认方案后按路线图 W1 启动：

1. **D1**：建库（执行 `init.sql` + `seed_dicts.sql`）——可由你审核 DDL 后直接跑
2. **D2~D3**：FastAPI 脚手架 + SQLAlchemy ORM + L1 规范化基础
3. **D4~D5**：L3 段位解析 + 10 个手工模板（NM1、NSX、TMax、SCB 等主流系列）
4. **D6~D7**：端到端 demo（上面 walkthrough 的例子真实跑通）

W2 末你能看到：**输入 `正泰 NMI-63s/33OO 10a g 塑壳断路器`，系统返回 §1.7 E1 样例的完整 JSON**。

整个过程我会用 todo list 同步进度，并在 `progress.txt` 记录跨会话上下文。




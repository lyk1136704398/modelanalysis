# 同字符多值问题 — 深化方案与备选对比

针对原方案 `unified-parse-solution-complete-0e0ea2.md` §1.4 B3 `slot_lookup` 提出的"同字符多值"机制进行**实施级细化**，补齐边界条件、降级链、缓存与离群检测；并对比 5 种备选方案，给出推荐路径。

> 本文为对原文档的补充与替换草案，**不重写整个方案**，仅聚焦 §1.4 B3 + §2.3 L3 段位解析这两节相关的实现细节。

---

## 0 · 问题再定义（不止 `S` 一个字符）

"同字符多值"在型号编码里是**普遍现象**，原文档只举了 `S` 一例，下面把真实业务里的全部子类型列清：

| 子类型 | 触发条件 | 示例 |
|:---|:---|:---|
| **T1 同字符 + 数值上下文** | 字符相同，但不同的 `frame` / `voltage` 下数值不同 | `S@NM1-63=15kA`、`S@NM1-100=30kA` |
| **T2 同字符 + 系列上下文** | 字符相同，但不同系列含义不同 | `S` 在 `NM1` 表分断等级，在 `S11` 油变里是系列前缀本身 |
| **T3 同字符 + 位置上下文** | 同一型号串内字符出现多次，每个位置语义不同 | `NM1-63S/3300 G` 中 `3` 出现 4 次（第 1 位=极数、第 2 位=脱扣类型、第 3 位=附件、第 4 位=特殊功能） |
| **T4 同数字 + 字段含义** | 数字本身既能当 frame 也能当 trip_current | `NM1-63 16A`：63 是 frame，16 是 trip_current |
| **T5 同字符 + 厂商/标准** | 同字符在不同厂商解码不同 | 正泰 `S=标准型`、施耐德 `S=隔离型` |
| **T6 同字符 + 隐含上下文** | 字符所代表的值依赖未在型号串中显式出现的属性（如电压等级） | `H@NM1-100` 在 380V/690V 下分断能力不同（部分系列） |
| **T7 字符缺省** | 应有该字符但用户省略 | `NM1-63/3300` 缺 grade 字符，需要默认/补全 |
| **T8 字符未知** | 用户输入了不在已知集合内的字符 | `NM1-63X` 中 `X` 不在 `{S,H,E}` 内 |

**原方案 `slot_lookup` 复合 key 主要解决 T1+T3**；T2/T4/T5 通过"系列识别 + 模板路由"在 L2 层规避；T6 当前**未解**；T7/T8 在原方案中**仅靠 LLM 兜底**，没有规范化的降级链。

> 本方案的目标：在保留 `slot_lookup` 核心机制的前提下，**显式覆盖 T6/T7/T8 三类边界**，并通过元数据表 + 三级匹配让"未命中"变成可观测、可修复、可学习的状态。

---

## 1 · 原方案的能力与盲点

### 1.1 原方案核心机制（回顾）

```sql
-- 关键三列：
-- table_name   : 用 slot_def.lookup_table 路由到具体表
-- context_key  : "|" 分隔的字符串，如 "NM1|63"
-- raw_char     : 提取出来的原始字符，如 "S"
-- 唯一键     : (table_name, context_key, raw_char)
```

运行时流程（原文档 §2.3）：

1. 按 `slot_def.slot_order` 升序解析每个 slot
2. 已解析的 slot 进入"上下文栈"
3. 当前 slot `value_type=lookup` 时：拼 `context_key = lookup_context 各 slot 值用 | 连接` → 查表

### 1.2 原方案能解决的

- ✅ T1 同字符 + 数值上下文：`NM1|63` vs `NM1|100` 走不同行
- ✅ T3 同字符 + 位置上下文：每个 slot 走自己的 `lookup_table`
- ✅ T2 同字符 + 系列上下文：先识别系列、再选模板，模板内 `lookup_table` 已隐含系列

### 1.3 原方案未明确回答的 10 个问题

| # | 问题 | 原方案描述 | 影响 |
|:---|:---|:---|:---|
| Q1 | `context_key` 拼接顺序如何固定？ | 仅举例 `NM1\|63`，未说"按 lookup_context 的列表顺序" | 拼错导致全 MISS |
| Q2 | `raw_char` 是否大小写敏感？ | 未说 | `s` vs `S` 走不同路径 |
| Q3 | 上下文中数值字段的规范化？ | 未说 | `063` vs `63` 不命中 |
| Q4 | 上下文部分缺失（如 frame 没识别出来）怎么办？ | 未说 | slot 直接失败 |
| Q5 | `raw_char` 是已知集合外的字符（如 `NM1-63X`）怎么办？ | 仅说"LLM 兜底" | 没有结构化降级 |
| Q6 | frame 识别为 `80`（NM1 没有 80 壳架）怎么办？ | 未说 | 直接 MISS，体验差 |
| Q7 | 用户没填 grade 字符（缺省）怎么办？ | `slot_def.default_value` 但与 lookup 关系未说 | 默认值是 raw 还是 parsed？ |
| Q8 | 同一 (table, ctx_key) 下 raw_char 集合谁来维护？ | 散落在数据里，无元数据表 | 无法做"未知字符"检测 |
| Q9 | 性能：每次查 MySQL 太慢 | Redis Hash 缓存（§1.9） | 缓存 key 设计未与 ctx_key 规范化对齐 |
| Q10 | T6 隐含上下文（如电压）怎么处理？ | 未涉及 | 部分系列分断会错 |

下面 §2 用一份增强方案统一回答这 10 个问题。

---

## 2 · 强化方案 v3.1 — `slot_lookup` 三级匹配 + 元数据 + 规则归并

### 2.1 数据库 DDL 增量

**思路**：保留 `slot_lookup`，仅做**追加式**变更（新增列、不改语义）；新增 `slot_lookup_meta` 元数据表负责"完整集合"与降级策略；可选新增 `slot_lookup_rule` 把 frame 区间归并的规则化表达存起来（高级特性）。

#### 2.1.1 `slot_lookup` 增量

```sql
ALTER TABLE slot_lookup
  ADD COLUMN match_level    VARCHAR(16) DEFAULT 'exact'
              COMMENT 'exact / wildcard / nearest / default' AFTER raw_char,
  ADD COLUMN context_key_norm VARCHAR(256)
              COMMENT '规范化后 ctx_key，与 context_key 同步写入' AFTER context_key,
  ADD COLUMN raw_char_norm  VARCHAR(32)
              COMMENT '规范化后 raw_char，与 raw_char 同步写入' AFTER raw_char,
  ADD COLUMN priority       INT DEFAULT 100
              COMMENT '同 (table, ctx, raw) 时优先级（高=先选）' AFTER confidence,
  ADD KEY idx_table_ctx_norm (table_name, context_key_norm, raw_char_norm),
  ADD KEY idx_table_level    (table_name, match_level);
```

**新增字段语义**：
- `match_level`：标记该行属于哪一级匹配。`exact`=精确；`wildcard`=上下文含 `*`；`nearest`=数值近邻；`default`=兜底。
- `context_key_norm` / `raw_char_norm`：写入前经过 §2.2 规范化函数；查询永远走规范化字段，避免大小写/空白问题。
- `priority`：同一规范化 key 下若多行（如 wildcard 行 + exact 行同时存在），按 priority 取最高。

#### 2.1.2 `slot_lookup_meta` 新表（元数据 + 降级策略）

```sql
CREATE TABLE slot_lookup_meta (
  id                BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  table_name        VARCHAR(64)  NOT NULL,
  context_key_norm  VARCHAR(256) NOT NULL COMMENT '规范化 ctx_key，* 表示通配',
  raw_char_set      JSON         NOT NULL COMMENT '该 ctx 下完整 raw_char 集合 ["S","H","E"]',
  default_raw       VARCHAR(32)  COMMENT '当用户省略 raw_char 时使用',
  fallback_strategy VARCHAR(32)  DEFAULT 'wildcard'
                    COMMENT 'wildcard / nearest / default / fail',
  numeric_context_field VARCHAR(64)
                    COMMENT '当 fallback=nearest 时，按哪个 ctx 字段做数值近邻',
  numeric_context_values JSON
                    COMMENT '该字段已知的离散取值 [63,100,225,400,630,800,1250]',
  sample_count      INT DEFAULT 0,
  is_complete       TINYINT(1) DEFAULT 0
                    COMMENT '人审确认 raw_char_set 是否完整',
  induced_from_job  BIGINT UNSIGNED,
  description       TEXT,
  is_active         TINYINT(1) DEFAULT 1,
  created_at        TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  updated_at        TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  UNIQUE KEY uk_table_ctx (table_name, context_key_norm),
  KEY idx_table (table_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='段位查表元数据';
```

**示例数据（NM1_BREAKING）**：

| table_name | context_key_norm | raw_char_set | default_raw | fallback_strategy | numeric_context_field | numeric_context_values |
|:---|:---|:---|:---|:---|:---|:---|
| NM1_BREAKING | `NM1\|63` | `["S","H"]` | S | wildcard | frame | — |
| NM1_BREAKING | `NM1\|100` | `["S","H","E"]` | S | wildcard | frame | — |
| NM1_BREAKING | `NM1\|400` | `["S","H","E"]` | S | wildcard | frame | — |
| NM1_BREAKING | `NM1\|*` | `["S","H","E"]` | S | nearest | frame | `[63,100,225,400,630,800,1250]` |

**作用**：
- 检测 T8（用户输入未知字符）：拿 `raw_char` 与 `raw_char_set` 比对
- 检测 T6（数值近邻）：当 `frame=80` MISS 时按 `numeric_context_values` 找最近邻 `100`
- 处理 T7（字符缺省）：用 `default_raw`

#### 2.1.3 `slot_lookup_rule` 新表（可选 — 规则化表达）

当某个 `lookup_table` 在数值维度上有大量重复（如 NM1_BREAKING 中 `S` 在 frame ∈ {100,225} 都=30kA），可用区间规则替代穷举：

```sql
CREATE TABLE slot_lookup_rule (
  id                BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
  table_name        VARCHAR(64)  NOT NULL,
  raw_char_norm     VARCHAR(32)  NOT NULL,
  context_predicates JSON       NOT NULL
                    COMMENT '[{field:"series",op:"=",value:"NM1"},{field:"frame",op:"in_range",value:[100,300]}]',
  parsed_value      VARCHAR(128),
  numeric_value     DECIMAL(18,4),
  unit_code         VARCHAR(32),
  priority          INT DEFAULT 100,
  description       VARCHAR(256),
  is_active         TINYINT(1) DEFAULT 1,
  created_at        TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  KEY idx_table (table_name),
  KEY idx_table_raw (table_name, raw_char_norm)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='段位查表区间规则（可选）';
```

**示例（替代 NM1_BREAKING 的部分行）**：

| raw_char | context_predicates | parsed_value | priority |
|:---|:---|:---|:---|
| S | `[{f:"series",op:"=",v:"NM1"},{f:"frame",op:"<=",v:63}]` | 15kA | 200 |
| S | `[{f:"series",op:"=",v:"NM1"},{f:"frame",op:"in_range",v:[100,225]}]` | 30kA | 180 |
| S | `[{f:"series",op:"=",v:"NM1"},{f:"frame",op:"in_range",v:[400,630]}]` | 35kA | 180 |
| S | `[{f:"series",op:"=",v:"NM1"},{f:"frame",op:">=",v:800}]` | 40kA | 180 |

**与 `slot_lookup` 的优先级**：先查 exact `slot_lookup`，MISS 再走 `slot_lookup_rule`，仍 MISS 再走元数据降级。

> 这是**进阶特性**，MVP 阶段可不实现，仅在数据规模膨胀（500+ 系列、每系列十几 frame）后启用。

---

### 2.2 `context_key` 规范化协议

**问题**：原方案没有规定如何从 `["series","frame"]` + `{series:"nm1", frame:"063"}` 拼出 ctx_key，可能产出 `nm1|063`、`NM1|63`、`63|NM1` 三种不一致的形式。

**协议（强约束）**：

```
RULE 1  按 slot_def.lookup_context 数组顺序拼接（绝不允许字段名字典序）
RULE 2  分隔符固定为 `|`（U+007C）
RULE 3  字段值规范化：
        a. 字符串：strip + upper
        b. 数值：转 int 后 str（去前导零，去小数末零）
        c. 已知别名：先经 value_norm_map 取 standard_value 再做 a/b
RULE 4  缺失字段用 `*` 占位（不允许跳过）
RULE 5  写入与查询都走规范化，DB 中冗余存原值便于审计
```

**Python 实现**：

```python
# core/slot_resolver/context_key.py

def build_context_key(
    lookup_context: list[str],
    parsed_slots: dict[str, dict],
) -> str:
    """根据 slot_def.lookup_context 顺序拼接已解析 slot 的规范化值。

    Args:
        lookup_context: 例 ["series", "frame"]
        parsed_slots: 例 {"series":{"value":"nm1"}, "frame":{"value":"063"}}

    Returns:
        规范化 ctx_key，例 "NM1|63"；缺失字段填 "*"。
    """
    parts: list[str] = []
    for field in lookup_context:
        slot = parsed_slots.get(field)
        if slot is None or slot.get("value") in (None, ""):
            parts.append("*")
        else:
            parts.append(_normalize_ctx_value(slot["value"]))
    return "|".join(parts)


def _normalize_ctx_value(val) -> str:
    s = str(val).strip().upper()
    # 数值统一去前导零
    try:
        return str(int(float(s)))
    except (ValueError, TypeError):
        return s


def normalize_raw_char(raw: str) -> str:
    """raw_char 规范化：strip + upper + Unicode NFKC（半全角统一）。"""
    import unicodedata
    return unicodedata.normalize("NFKC", raw.strip()).upper()
```

---

### 2.3 三级匹配降级链

**目标**：把 MISS 从"非 0 即 1"变成 4 级渐进，每级都给一个置信度，让 L4 验证聚合层能合理降权。

```
                       ┌───────────────────────────────┐
                       │  raw_char + ctx_key 已规范化  │
                       └──────────────┬────────────────┘
                                      ▼
                         ┌────────────────────────────┐
                         │  L0 · Redis Hash 缓存命中  │ ───→ 返回 (cached, 1.00)
                         │  km:slot_lookup:{tbl}:{ctx}│
                         └────────┬───────────────────┘
                                  ▼ MISS
                         ┌────────────────────────────┐
                         │  L1 · MySQL exact 匹配     │ ───→ 返回 (exact, 1.00)
                         │  match_level='exact'       │
                         └────────┬───────────────────┘
                                  ▼ MISS
                         ┌────────────────────────────┐
                         │  L2 · wildcard ctx 匹配     │ ───→ 返回 (wildcard, 0.70)
                         │  ctx 中将某字段替换为 *     │
                         └────────┬───────────────────┘
                                  ▼ MISS
                         ┌────────────────────────────┐
                         │  L3 · 数值近邻              │ ───→ 返回 (nearest, 0.60)
                         │  按 meta.numeric_context    │
                         │  _values 找最近 frame       │
                         └────────┬───────────────────┘
                                  ▼ MISS
                         ┌────────────────────────────┐
                         │  L4 · default_raw 兜底     │ ───→ 返回 (default, 0.40)
                         │  raw 缺省但 meta.default_raw│
                         │  存在时使用                 │
                         └────────┬───────────────────┘
                                  ▼ MISS
                         ┌────────────────────────────┐
                         │  写 outlier_record          │
                         │  返回 None → LLM 兜底       │
                         └────────────────────────────┘
```

**Python 实现（核心）**：

```python
# core/slot_resolver/lookup.py
from dataclasses import dataclass
from typing import Optional

@dataclass
class LookupResult:
    parsed_value: str
    numeric_value: Optional[float]
    unit_code: Optional[str]
    match_level: str          # cached/exact/wildcard/nearest/default
    confidence: float
    evidence: dict            # 用于写 parse_log.slot_results.evidence


class SlotLookupResolver:
    LEVEL_CONFIDENCE = {
        "cached":   1.00,
        "exact":    1.00,
        "wildcard": 0.70,
        "nearest":  0.60,
        "default":  0.40,
    }

    def __init__(self, conn, redis):
        self.conn = conn
        self.redis = redis

    def resolve(
        self,
        table_name: str,
        ctx_key: str,
        raw_char: str,
    ) -> Optional[LookupResult]:
        raw = normalize_raw_char(raw_char) if raw_char else ""

        # L0 cache
        cached = self._try_cache(table_name, ctx_key, raw)
        if cached:
            return cached

        # L1 exact
        row = self._query_exact(table_name, ctx_key, raw)
        if row:
            self._populate_cache(table_name, ctx_key)
            return self._to_result(row, "exact")

        # 取 meta 看降级策略
        meta = self._get_meta(table_name, ctx_key)

        # L2 wildcard：把 ctx_key 各字段轮流替换为 *
        for fb_ctx in self._gen_wildcard_contexts(ctx_key):
            row = self._query_exact(table_name, fb_ctx, raw)
            if row:
                return self._to_result(row, "wildcard",
                    extra={"matched_ctx": fb_ctx, "original_ctx": ctx_key})

        # L3 数值近邻
        if meta and meta["fallback_strategy"] == "nearest":
            nearest_ctx = self._find_nearest_numeric_ctx(ctx_key, meta)
            if nearest_ctx:
                row = self._query_exact(table_name, nearest_ctx, raw)
                if row:
                    return self._to_result(row, "nearest",
                        extra={"matched_ctx": nearest_ctx, "original_ctx": ctx_key})

        # L4 default_raw
        if meta and meta.get("default_raw") and not raw:
            row = self._query_exact(table_name, ctx_key, meta["default_raw"])
            if row:
                return self._to_result(row, "default",
                    extra={"used_default": meta["default_raw"]})

        # 全 MISS：检测离群
        self._record_outlier(table_name, ctx_key, raw, meta)
        return None

    # —— 实现细节略，以下方法都很短 —— #
    def _try_cache(self, table, ctx, raw) -> Optional[LookupResult]:
        cache_key = f"km:slot_lookup:{table}:{ctx}"
        val = self.redis.hget(cache_key, raw)
        if val:
            return LookupResult(**json.loads(val), match_level="cached",
                                confidence=1.0, evidence={"cache_hit": True})
        return None

    def _query_exact(self, table, ctx, raw):
        return self.conn.execute(
            "SELECT parsed_value, numeric_value, unit_code, confidence "
            "FROM slot_lookup "
            "WHERE table_name=%s AND context_key_norm=%s AND raw_char_norm=%s "
            "AND is_active=1 ORDER BY priority DESC LIMIT 1",
            (table, ctx, raw)
        ).fetchone()

    def _gen_wildcard_contexts(self, ctx_key: str):
        """把 ctx_key="NM1|63" 拆出 ["*|63", "NM1|*"]"""
        parts = ctx_key.split("|")
        for i in range(len(parts)):
            if parts[i] == "*":
                continue
            yield "|".join(parts[:i] + ["*"] + parts[i+1:])

    def _find_nearest_numeric_ctx(self, ctx_key, meta):
        # 实现：按 meta.numeric_context_values 找与 ctx_key 中数值字段最近的值
        ...

    def _record_outlier(self, table, ctx, raw, meta):
        # 写 outlier_record 表，type=lookup_miss / unknown_raw_char
        ...
```

**关键决策**：
- 所有降级路径的 `match_level` 与置信度都进 `parse_log.slot_results.evidence`，证据链完整可追溯
- `wildcard` 与 `nearest` 都需要 `slot_lookup_meta` 配置，工具链 S3 阶段自动生成 meta 行
- `default_raw` 仅当 `raw=""`（用户缺省）时使用，不会盖掉用户错填的字符

---

### 2.4 离群检测与本体校验

#### 2.4.1 输入端：未知 `raw_char` 检测（T8）

```python
def detect_unknown_raw_char(table, ctx_key, raw, meta) -> Optional[dict]:
    if not meta:
        return None
    raw_set = set(meta["raw_char_set"])
    if raw not in raw_set:
        return {
            "type": "unknown_raw_char",
            "table": table,
            "context_key": ctx_key,
            "expected": list(raw_set),
            "actual": raw,
            "severity": "high",
        }
    return None
```

→ 写入 `outlier_record`，触发 P1 复核；同时 LLM 兜底尝试给出建议值。

#### 2.4.2 输入端：未知数值上下文（T6）

```python
def detect_unknown_numeric_ctx(ctx_key, meta) -> Optional[dict]:
    """frame=80 但 NM1 已知 frame ∈ {63,100,225,400,...} 时报警。"""
    if not meta or not meta.get("numeric_context_values"):
        return None
    field = meta["numeric_context_field"]
    known_values = set(meta["numeric_context_values"])
    # 从 ctx_key 中提取该字段对应位置的值
    actual = _extract_field_from_ctx(ctx_key, field)
    if actual is not None and int(actual) not in known_values:
        return {
            "type": "unknown_numeric_context",
            "field": field,
            "expected": sorted(known_values),
            "actual": actual,
            "severity": "medium",
        }
    return None
```

#### 2.4.3 输出端：本体校验（与原方案 A7 衔接）

`slot_lookup` 命中后，`parsed_value` 必须落在 `attribute_allowed_value[device_type, attribute_code]` 内：

```python
def validate_against_ontology(slot_def, lookup_result, attr_allowed_values) -> dict:
    av = attr_allowed_values.get((slot_def.device_type_id, slot_def.attribute_code))
    if not av:
        return {"ok": True, "reason": "no_ontology"}

    val = lookup_result.numeric_value or lookup_result.parsed_value
    if av.value_kind == "enum":
        ok = val in av.standard_values
    elif av.value_kind == "range":
        ok = av.range_min <= float(val) <= av.range_max
        if ok and av.range_enum_subset and float(val) not in av.range_enum_subset:
            return {"ok": True, "warning": "rare_value", "score_factor": 0.9}
    elif av.value_kind == "regex":
        ok = re.match(av.regex_pattern, str(val)) is not None

    if not ok:
        return {"ok": False, "reason": f"out_of_{av.value_kind}",
                "expected": av.summary(), "actual": val,
                "score_factor": 0.5}
    return {"ok": True}
```

→ 不一致时同样写 `outlier_record`，slot_score 乘以 score_factor。

---

### 2.5 缓存策略

**Redis 键设计（与原方案 §1.9 对齐 + 细化）**：

| Key | 类型 | 字段/值 | TTL | 写时机 |
|:---|:---|:---|:---|:---|
| `km:slot_lookup:{table}:{ctx_norm}` | Hash | field=raw_char_norm, value=JSON(parsed_value, numeric_value, unit_code) | 24h | L1 命中后批量回填该 ctx 下所有 raw |
| `km:slot_lookup_meta:{table}:{ctx_norm}` | String(JSON) | 完整 meta 行 | 24h | resolver 启动时预热 |
| `km:slot_lookup_idx:{table}` | Set | 该 table 下所有 ctx_norm | 24h | 工具链导入 + 增量审核时刷新 |

**预热策略**：服务启动时按 `slot_lookup` 命中频次 Top-N（来自 `parse_log` 统计）批量加载到 Redis Hash。

**失效策略**：
- 模板/查表后台 reload（`POST /api/v1/admin/templates/reload`）→ 清掉对应 `km:slot_lookup:{table}:*`
- `review_feedback.applied_to_lookup=1` 时只清单条 Hash 字段，不全表清

---

## 3 · 备选方案对比

下面 5 种方案中 A 是原方案、B/C/D/E 为替代或正交方向。

### 3.1 方案 A · 复合 key 字符串拼接（原方案）

**机制**：`slot_lookup(table_name, context_key="NM1|63", raw_char="S") → 15kA`

| 维度 | 评价 |
|:---|:---|
| 表达力 | ★★★☆☆ 二维上下文+raw 即可，三维以上拼接稀疏 |
| 可读性 | ★★★★★ 表格直观，业务方能直接看 |
| 维护成本 | ★★★★☆ 增量加行即可，无 SQL 改动 |
| 性能 | ★★★★☆ 唯一键索引快，配 Redis Hash 极快 |
| 扩展性 | ★★★☆☆ ctx 字段顺序变更需要重建 ctx_key |
| 适合场景 | 上下文 ≤2 个字段、raw 是离散字符 |

### 3.2 方案 B · 决策树 / 规则树

**机制**：用 if-else 决策树（series → frame → grade → 值），每层一个分支节点。

```yaml
# 概念示意，存储为 JSON tree
- if: series == "NM1"
  branches:
    - if: frame <= 63
      branches:
        - if: grade == "S"  → 15kA
        - if: grade == "H"  → 30kA
    - if: frame in [100, 225]
      branches:
        - if: grade == "S"  → 30kA
        ...
```

| 维度 | 评价 |
|:---|:---|
| 表达力 | ★★★★★ 任意嵌套条件、范围、否定 |
| 可读性 | ★★★☆☆ 树形 YAML 可读，但 100+ 节点后混乱 |
| 维护成本 | ★★☆☆☆ 改一处需理解整棵树 |
| 性能 | ★★★★☆ 内存中 walk tree，O(depth) |
| 扩展性 | ★★★★☆ 加分支不改其他节点 |
| 适合场景 | 业务规则强嵌套、跨多字段联动 |

**与 A 的关系**：B 是 A 的超集，但需要规则引擎运行时（如 [json-logic-py](https://pypi.org/project/json-logic/) 或自实现）。MVP 不建议。

### 3.3 方案 C · 多列 context（normalized form）

**机制**：放弃字符串拼接 ctx_key，给 `slot_lookup` 增加 N 列上下文字段：

```sql
CREATE TABLE slot_lookup_v2 (
  table_name      VARCHAR(64) NOT NULL,
  ctx_series      VARCHAR(64),
  ctx_frame       INT,
  ctx_voltage     INT,
  ctx_pole_count  INT,
  raw_char        VARCHAR(32) NOT NULL,
  parsed_value    VARCHAR(128),
  ...
  KEY idx_full (table_name, ctx_series, ctx_frame, raw_char)
);
```

查询时 `WHERE ctx_series='NM1' AND ctx_frame=63 AND raw_char='S'`，缺失字段 `IS NULL`。

| 维度 | 评价 |
|:---|:---|
| 表达力 | ★★★★☆ N 维支持好，但列数固定 |
| 可读性 | ★★★★☆ SQL 友好 |
| 维护成本 | ★★★☆☆ 加上下文字段需要 ALTER TABLE |
| 性能 | ★★★★★ MySQL 索引最优 |
| 扩展性 | ★★☆☆☆ 上下文字段变化需 schema 迁移 |
| 适合场景 | 上下文字段固定、需要复杂范围查询 |

**与 A 的关系**：本质等价，trade-off 在 schema 灵活性 vs 查询性能。如果上下文字段超过 3 个，C 优于 A。

### 3.4 方案 D · 表达式规则（推荐次选）

**机制**：原方案 §2.1.3 提到的 `slot_lookup_rule` 单独运行，把 frame 区间归并写成谓词：

```yaml
- raw: S
  predicates:
    - {field: series, op: '=', value: NM1}
    - {field: frame, op: 'in_range', value: [100, 225]}
  parsed: 30kA
```

运行时按 priority 排序逐条 evaluate。

| 维度 | 评价 |
|:---|:---|
| 表达力 | ★★★★★ 可表达区间、否定、组合 |
| 可读性 | ★★★★☆ 业务方能看懂谓词列表 |
| 维护成本 | ★★★★☆ 规则少时易管，多了乱 |
| 性能 | ★★★☆☆ O(规则数) 顺序匹配，需配索引或哈希前缀剪枝 |
| 扩展性 | ★★★★★ 增加上下文字段无 schema 变更 |
| 适合场景 | 跨 frame 大量重复值、需要范围语义 |

**与 A 的关系**：D 用作 A 的"二级回退"，先精确表查 A，A 全 MISS 才走 D。**本方案推荐 §2.1.3 把 D 作为可选补充而非替代**。

### 3.5 方案 E · 向量学习型（kNN）

**机制**：把 `(series, frame, raw_char) → parsed_value` 训练成一个 embedding，运行时用 kNN 检索。

| 维度 | 评价 |
|:---|:---|
| 表达力 | ★★★☆☆ 学到的是统计规律，不是规则 |
| 可读性 | ★☆☆☆☆ 黑盒 |
| 维护成本 | ★★☆☆☆ 改值需重训 |
| 性能 | ★★★★☆ Faiss 毫秒级 |
| 扩展性 | ★★★★☆ 新数据加进训练集即可 |
| 适合场景 | 规则不完全可枚举、变形输入多 |

**与 A 的关系**：E 适合作为 A/B/C/D 全 MISS 后的"软兜底"（在 LLM 之前），而不是核心机制。原方案 L2 通道 C（Faiss 历史库）已经是这一思路的产品化，不需要再加一个 lookup 层级的向量。**不推荐**。

### 3.6 五方案矩阵

| 方案 | 表达力 | 可读 | 维护 | 性能 | 扩展 | MVP 推荐度 |
|:---|:---:|:---:|:---:|:---:|:---:|:---:|
| **A 原方案 + 增强**（本文档 §2） | ★★★★ | ★★★★★ | ★★★★ | ★★★★ | ★★★★ | ★★★★★ |
| B 决策树 | ★★★★★ | ★★★ | ★★ | ★★★★ | ★★★★ | ★★ |
| C 多列 context | ★★★★ | ★★★★ | ★★★ | ★★★★★ | ★★ | ★★★ |
| D 表达式规则 | ★★★★★ | ★★★★ | ★★★★ | ★★★ | ★★★★★ | ★★★（作为 A 补充） |
| E 向量 kNN | ★★★ | ★ | ★★ | ★★★★ | ★★★★ | ★（已被 L2 通道 C 覆盖） |

---

## 4 · 推荐落地路径（增量上线）

不要一次推 v3.1 全套，按下面三个阶段渐进。

### 4.1 MVP 阶段（W1 - W2，对应原文档 §6 阶段一）

**目标**：用最小变更跑通端到端 walkthrough。

- 沿用原 `slot_lookup` 表结构
- 实现 §2.2 `context_key` 规范化（必做，否则 25% 误命中）
- 实现 L0 cache + L1 exact 两级匹配
- 不实现 wildcard/nearest/default
- 不建 `slot_lookup_meta`、`slot_lookup_rule`

**交付**：`SlotLookupResolver` 仅含 `_try_cache` + `_query_exact` 两个方法，约 80 行代码。

### 4.2 增强阶段（W3 - W4，对应原文档 §6 阶段二）

**目标**：在工具链阶段 S3 之后，自动生成 `slot_lookup_meta`，启用 wildcard + nearest + default。

- ALTER `slot_lookup` 加新列（§2.1.1）
- 建 `slot_lookup_meta`（§2.1.2）
- 工具链 S3 后增加一个子阶段 S3.5："从 `slot_lookup` 聚合生成 meta"
- 实现完整三级匹配降级链
- 启用未知 raw / 未知 numeric ctx 检测
- `outlier_record` 的 `outlier_type` 增加 `lookup_miss`、`unknown_raw_char`、`unknown_numeric_context` 三个枚举值

**交付**：`SlotLookupResolver` 完整版（约 250 行），离群报告 dashboard。

### 4.3 高阶阶段（W5+，仅在数据规模触发时）

**触发条件**：当 `slot_lookup` 行数 > 5000 或同 raw_char 在数值维度上重复率 > 30%。

- 建 `slot_lookup_rule`（§2.1.3）
- 工具链增加一个子阶段："从 `slot_lookup` 聚合生成区间规则"
- Resolver 增加 `_query_rule` 方法，介于 exact 与 wildcard 之间

---

## 5 · Walkthrough：4 个真实场景

### 5.1 场景一 · 标准输入（命中 L1 exact）

**输入**：`NM1-63S/3300 10A G`

| 步骤 | 内容 |
|:---|:---|
| L1 解析 series | `NM1` |
| L1 解析 frame | `63` |
| 当前 slot | `grade`，`lookup_table=NM1_BREAKING`，`lookup_context=["series","frame"]` |
| 提取 raw | `S` |
| ctx_key 规范化 | `NM1\|63` |
| Redis cache | MISS |
| L1 exact | 命中 `(NM1_BREAKING, NM1\|63, S) → 15kA` |
| 本体校验 | `15` ∈ `breaking_capacity.range_enum_subset` ✓ |

**结果**：`{value: 15, unit: kA, match_level: exact, confidence: 1.00}`

### 5.2 场景二 · 未知 frame（命中 L3 nearest）

**输入**：`NM1-80S/3300 32A`（NM1 实际没有 80 壳架，但用户填了）

| 步骤 | 内容 |
|:---|:---|
| frame 解析 | `80` |
| ctx_key | `NM1\|80` |
| L1 exact | MISS |
| L2 wildcard `NM1\|*` | 该行 fallback_strategy=nearest，走 L3 |
| L3 nearest | 查 meta `numeric_context_values=[63,100,225,400,...]`，最近邻 `100` |
| 用 `NM1\|100` 重查 | 命中 `S → 30kA` |
| 写 outlier_record | type=unknown_numeric_context, expected=[63,100,...], actual=80, severity=medium |

**结果**：`{value: 30, unit: kA, match_level: nearest, confidence: 0.60, evidence: {original_ctx: "NM1|80", matched_ctx: "NM1|100"}}`

整体 slot_score 降到 0.6，触发 P2 复核。

### 5.3 场景三 · 缺失 series 上下文（命中 L2 wildcard）

**输入**：用户在某 ERP 字段里只填了 `63S/3300`（系列名在另一个字段里没传过来）

| 步骤 | 内容 |
|:---|:---|
| series 解析 | 失败（无锚点） |
| frame 解析 | `63` |
| ctx_key | `*\|63` |
| L1 exact 在 `NM1_BREAKING` | MISS（NM1_BREAKING 表只有 NM1 系列数据） |
| L2 wildcard `*\|63` | 仍 MISS |
| 触发 L4 多模板候选 | 退回 L2 通道，让其他 series 模板（NSX、TMax）尝试 |

**结果**：返回多个候选：`{NM1: 15kA, NSX: 30kA, TMax: 25kA}`，让 L4 验证聚合层用其他证据（描述段、关键字）做投票。

### 5.4 场景四 · 离群字符（MISS → LLM 兜底）

**输入**：`NM1-63X/3300 10A`（X 不在 `{S,H,E}` 内）

| 步骤 | 内容 |
|:---|:---|
| 提取 raw | `X` |
| ctx_key | `NM1\|63` |
| meta 检测 | `X` 不在 `raw_char_set=[S,H]` 内 → unknown_raw_char |
| 全级别 MISS | L0/L1/L2/L3/L4 都不命中 |
| 写 outlier_record | type=unknown_raw_char, expected=[S,H], actual=X, severity=high |
| LLM 兜底 | prompt 给出 `attribute_allowed_value` 全集 + 上下文，要求结构化输出 |
| LLM 输出 | `{value: null, action: "ask_user", reasoning: "X 不属于 NM1-63 已知分断等级"}` |

**结果**：触发 P0 强制人审，避免错误数据流入历史库。

---

## 6 · 与原文档的衔接清单

| 原文档位置 | 操作 | 说明 |
|:---|:---|:---|
| §0.3 关键能力对照 | **更新** | "解决同字符多值"那行加补充："+ 三级匹配降级链 + 离群检测" |
| §1.4 B3 `slot_lookup` DDL | **替换** | 用 §2.1.1 增强后的 DDL |
| §1.4 B3 数据样例 | **保留** | 现有 11 行数据继续有效，仅追加 `match_level=exact` |
| §1.4 B3 后追加 B4 `slot_lookup_meta` | **新增章节** | 用 §2.1.2 内容 |
| §1.4 B3 后追加 B5 `slot_lookup_rule` | **新增章节（可选）** | 用 §2.1.3 内容，标记 "高阶" |
| §1.9 Redis 键设计 | **更新** | `km:slot_lookup:*` 键增加 `meta` 与 `idx` 两个变种 |
| §2.3 L3 段位解析 | **替换** | 用 §2.3 三级匹配降级链替换原 4 步描述 |
| §3 Step 3 walkthrough | **保留** | 现有例子是 L1 exact 命中，仍然成立；可在 §3 后补 §3 增 L2/L3 例子 |
| §4.1 工具链 S3 阶段 | **新增子阶段 S3.5** | 从 `slot_lookup` 聚合生成 `slot_lookup_meta` |
| §10 风险与应对 | **更新** | "段位字典不全" 那条改为 "三级匹配自动降级 + outlier_record 标红" |
| §12 文件交付清单 | **新增** | `core/slot_resolver/lookup.py` + `core/slot_resolver/context_key.py` |

---

## 7 · 总结

**回答原问题**："同字符多值（S 在 NM1-63 下=15kA，在 NM1-100 下=30kA）怎么解决？"

**核心机制（保留原方案）**：
- `slot_lookup` 表用 **(table_name, context_key, raw_char) → parsed_value** 三元组实现复合 key 查表
- `context_key` 由 `slot_def.lookup_context` 中已解析 slot 的值按顺序拼成 `NM1|63` 这样的字符串
- 同一个字符 `S` 在不同 ctx_key 下走不同行，**零特判**

**关键增强（本方案新增）**：

| 增强点 | 解决的问题 |
|:---|:---|
| `context_key` 规范化协议（§2.2） | 大小写、前导零、字段顺序导致的假 MISS |
| `slot_lookup_meta` 表（§2.1.2） | 元数据驱动的降级策略与离群检测 |
| 三级匹配降级链（§2.3） | T6/T7/T8 边界场景从 0/1 变成渐进 |
| 本体一致性校验（§2.4.3） | `slot_lookup` 输出必须落在 `attribute_allowed_value` 内 |
| Redis Hash 缓存细化（§2.5） | 命中 1 行后批量回填整个 ctx_key 下所有 raw |
| `slot_lookup_rule` 表（§2.1.3，可选） | 数值维度大量重复时的区间归并 |

**对原方案的影响**：**只追加，不破坏**——所有现有 SQL/数据/流程继续有效，新表与新字段都是可选启用的。

**推荐路径**：MVP（W1-W2）只做规范化 + L1 exact + Redis cache；W3-W4 加 meta 表 + 三级匹配；W5+ 视数据规模决定是否上规则归并。

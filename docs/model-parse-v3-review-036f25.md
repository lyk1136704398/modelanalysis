# 型号解析系统 v3 方案评审

整体方向正确（双轨架构 + 三级本体 + 段位上下文查表 + 四通道召回）已具备工业级骨架；以下评审按 **保留亮点 / P0 必改 / P1 应改 / P2 可优化** 四档列出可执行的修改点，每条标注方案中具体位置（节号或行号），方便你定位修订。

---

## 0 · 一句话结论

**方案在"思路完备性"上是合理的、可落地的；但有 10 余处会影响工程实施风险的设计点需要在 W1 启动前收紧**——否则会在 W3-W5 阶段出现规则污染、模板低质、冷启动 LLM 成本失控、上线后无法灰度回滚等问题。

---

## 1 · 保留并强化的亮点（不要改）

| # | 亮点 | 位置 |
|:---|:---|:---|
| ✓1 | **三级本体（device_type→category_attribute→attribute_allowed_value）** 把"类别可用属性"与"属性可用取值"解耦，是方案最大价值 | §1.3 A5/A6/A7 |
| ✓2 | **`slot_lookup` 复合 key 解决"同字符多值"** （S@63=15kA vs S@100=30kA）| §1.4 B3 |
| ✓3 | **四通道并行 + LLM 兜底**（关键字 / 模糊 / Faiss / LLM）层次化容错完整 | §2.2 |
| ✓4 | **字段级置信度 + 证据链**（`parse_log.slot_results`）可追溯，便于审计与归因 | §1.7 E1 |
| ✓5 | **5 阶段自动归纳管道**让人审从"写规则"降为"审规则" | §4 |
| ✓6 | **`outlier_record` + `range_enum_subset`** 自动识别非标值（如 14kA、125A），形成数据质量反馈 | §1.3 A7 + §1.8 F2 |
| ✓7 | **MSA 序列对齐 + 锚点驱动**比纯整串正则鲁棒 | §1.4 B2 + §4.1 S3 |
| ✓8 | **风险清单 §10** 已覆盖 LLM 漂移、模板爆炸、MySQL 5.7 限制等主要工程风险 | §10 |

---

## 2 · P0 · 启动前必改（10 条）

### A · 架构与表设计

#### A-P0-1 · `slot_lookup.context_key` 拼接歧义 + 索引长度风险
- **位置**：`@d:\code1\ModelAnalysis1\unified-parse-solution-complete-0e0ea2.md:511-528`
- **问题**：`context_key VARCHAR(256)`，注释里"复合 key,如 NM1|63"。①若 series 名含 `|`/`/`/空格（实测 ABB Tmax T1B、施耐德 ComPacT NSX 都含空格）会拼接冲突；②`utf8mb4 + VARCHAR(256)` 做 UNIQUE 索引接近 InnoDB 单列 767B 边界，实际只能用前 191 字符做索引；③`(table_name, context_key, raw_char)` 联合 UNIQUE 三列叠加更危险。
- **影响**：冷数据期不易暴露，**S3 阶段批量入库时会报 1062 / 1071 错误**；或更糟——索引"截断后"重复写入，导致查表逻辑命中错误行。
- **建议**：
  1. 新增 `context_key_hash CHAR(32)` 列存储 `MD5(JSON.stringify(context_obj))`，UNIQUE 索引建在 hash 列；
  2. `context_key` 改为 `VARCHAR(512)` 仅作展示与调试；
  3. 同时把 `context_obj JSON` 存原始上下文键值，便于 explain。

#### A-P0-2 · `model_template` 缺版本管理与状态机
- **位置**：`@d:\code1\ModelAnalysis1\unified-parse-solution-complete-0e0ea2.md:418-440`
- **问题**：仅有 `is_active` + `is_approved` 二元状态，缺 `version`、`parent_template_id`、`status` 字段。**无法支持**：①模板演进历史；②灰度对比；③回滚到上一版本。
- **影响**：W6-W8 阶段任何一次模板修订都需要直接 UPDATE 现网行，回滚只能改 `is_active=0` 但已写入 `parse_log` 的 `matched_template_id` 已成无主引用。
- **建议**：
  ```sql
  ALTER TABLE model_template
    ADD COLUMN version          VARCHAR(16) NOT NULL DEFAULT '1.0',
    ADD COLUMN parent_template_id BIGINT UNSIGNED COMMENT '上一版本',
    ADD COLUMN status           VARCHAR(16) NOT NULL DEFAULT 'draft' COMMENT 'draft/testing/active/deprecated',
    ADD COLUMN traffic_ratio    DECIMAL(4,3) DEFAULT 1.000 COMMENT '灰度流量占比',
    ADD UNIQUE KEY uk_template_version (template_id, version);
  ```
  并新建 `model_template_version` 历史快照表（仅在 status 变更时写一行）。

#### A-P0-3 · `slot_def.lookup_table` 字符串引用无外键约束
- **位置**：`@d:\code1\ModelAnalysis1\unified-parse-solution-complete-0e0ea2.md:466-490` + `@d:\code1\ModelAnalysis1\unified-parse-solution-complete-0e0ea2.md:506-528`
- **问题**：`slot_def.lookup_table VARCHAR(64)` 引用 `slot_lookup.table_name`（弱字符串），无外键、无字典。删除/重命名 `slot_lookup` 行时无校验，且写错（如 `NM1_BREAING` 拼写错）只能在运行时报"查表 MISS"。
- **建议**：
  1. 新建 `lookup_table_def` 字典表（id, table_name, description, attribute_code），把 `slot_def.lookup_table` 改成外键引用其 `id`；
  2. 或保留字符串但加 CHECK：管理接口删除 `slot_lookup` 末行时校验是否被 `slot_def` 引用。

### B · 运行时流水线

#### B-P0-1 · L1 第④"中英段分离"放在第⑤"噪声剥离"之前不合理
- **位置**：`@d:\code1\ModelAnalysis1\unified-parse-solution-complete-0e0ea2.md:998-1006`
- **问题**：先做"中英段分离"再"噪声剥离"，会导致量词噪声（"× 10 只"）已被分到中文描述段，剥离规则若过宽会误删中文有效信息（如"塑壳断路器"被误判为"规格说明"）。
- **建议**：调整顺序为 ① 字符归一 → ② 形近字纠错 → ③ 分隔符归一 → **④ 噪声剥离** → **⑤ 中英段分离** → ⑥ Did-you-mean → ⑦ 无分隔符切分。在文档对比表里同步修正。

#### B-P0-2 · L2 通道 D（LLM 兜底）触发条件过于简单
- **位置**：`@d:\code1\ModelAnalysis1\unified-parse-solution-complete-0e0ea2.md:1014`
- **问题**：当前规则 `A/B/C 最高分 < 0.6` 仅看最高分。**漏掉两类情况**：
  - 通道间分歧大（A=0.7、B=0.3、C=0.4）说明召回不一致，应仲裁；
  - 多个候选模板得分相近（top1=0.62, top2=0.61）也应仲裁。
- **建议**：触发条件改为：
  ```
  trigger_llm = (max_score < 0.6) 
             OR (std(channel_scores) > 0.2)
             OR (top1_template_score - top2_template_score < 0.05)
  ```

#### B-P0-3 · L4 多模板候选 tie-break 规则缺失
- **位置**：`@d:\code1\ModelAnalysis1\unified-parse-solution-complete-0e0ea2.md:1025-1039`
- **问题**：当 N 个候选模板得分相近（差距 < 0.05），方案没说"最终选哪个"。
- **建议**：明确 tie-break 顺序：① `priority` 高优先 → ② `regression_accuracy` 高优先 → ③ `is_approved=1` 优先 → ④ `sample_count` 高优先 → 仍 tie 则升级 LLM 仲裁（写入 `llm_call_log.call_purpose='tiebreak'`）。

### C · 构建期工具链

#### C-P0-1 · 5 万条 → 500 模板的可行性存疑
- **位置**：`@d:\code1\ModelAnalysis1\unified-parse-solution-complete-0e0ea2.md:11-26` + `@d:\code1\ModelAnalysis1\unified-parse-solution-complete-0e0ea2.md:1120-1149`
- **问题**：30 厂商 × 50 设备类型 = 1500 簇，平均 **33 条/簇**。MSA 在 < 20 条样本时几乎无法归纳出稳定模板，会大量产出"恰好覆盖训练集"的过拟合模板。
- **影响**：500 模板里可能 30%-40% 是低质量模板，污染 `keyword_index.associated_templates`，反而降低 L2 召回精度。
- **建议**：
  1. S3 阶段加 `MIN_SAMPLES_PER_CLUSTER = 30`（可配），低于阈值的簇**不生成模板**，标记为 `cluster_too_small`，运行时直接走 L2 通道 C/D；
  2. S3 输出 `template_quality_score`（基于簇内方差 + 模板复杂度），<0.7 的进黑名单待人审；
  3. 路线图（§6）和验收指标（§8）把"500 模板"改成"约 200-300 模板 + 黑名单 100-200 待审"。

#### C-P0-2 · 数据增强主要是字符级，语义变形覆盖不足
- **位置**：`@d:\code1\ModelAnalysis1\unified-parse-solution-complete-0e0ea2.md:1135-1149`
- **问题**：当前 7 类增强里 5 类是字符级扰动。**缺失**：
  - 单位中英变换："50A" ↔ "50安"、"3P" ↔ "三极"
  - 中英混排序："NM1 三极 63A" ↔ "NM1 3P 63A"
  - 标点变体："，→.、；→;"（OCR 常见）
  - 数字格式："3,300" / "3.3k" / "3.3 千"
  - 缩写展开："MCCB" ↔ "塑壳断路器"（已有但未列入增强）
- **建议**：在 §4.2 增强表加 5 行新规则；并明确每类增强占比目标（如字符级 40%、语义级 40%、冗余/缺失 20%），避免某类规则过多。

### D · 落地与运维

#### D-P0-1 · 反馈闭环防污染机制缺失
- **位置**：`@d:\code1\ModelAnalysis1\unified-parse-solution-complete-0e0ea2.md:808-823` + §0.2 反馈回写
- **问题**：`review_feedback` 直接驱动 `slot_lookup` / `keyword_index` 回写，**单个错误审核**（标错为 correct）就会污染规则，且**无回滚路径**。
- **影响**：W7-W8 引入用户审核后，规则质量会随审核员素质波动；问题难以定位。
- **建议**：
  1. 加"两阶段提交"：审核 → 进 `pending_change` 队列 → 影响 ≥3 条历史记录的变更需双人复核 → 才回写；
  2. 新建 `feedback_apply_log`(id, feedback_id, action, target_table, target_id, before_json, after_json, applied_at, rollback_sql) 全程留痕；
  3. 给 `review_feedback` 加 `reviewer_quality_score`（按历史一致率算），低质审核员的反馈仅作建议不直接落库。

#### D-P0-2 · 模板灰度发布机制缺失
- **位置**：`@d:\code1\ModelAnalysis1\unified-parse-solution-complete-0e0ea2.md:418-440` + §6 W8
- **问题**：方案里新模板只有 `is_approved` 0/1 二态。一旦审核通过立即 100% 流量。无法做"5%→50%→100%"灰度。
- **影响**：W8 灰度发布写在路线图里但**实现层面无支撑**。
- **建议**：
  1. 模板加 `traffic_ratio` 字段（见 A-P0-2）；
  2. L2 路由层用 `hash(input) % 1000 < traffic_ratio * 1000` 抽样命中新模板；
  3. 新增 `template_ab_test`(template_id_a, template_id_b, agreement_rate, started_at) 自动对比脚本，分歧 > 5% 报警。

---

## 3 · P1 · 应改（8 条，可在 W3-W6 内补）

### A 类

- **A-P1-1 · 缺属性间约束表**（§1.3 整组）
  - 当前本体只校验单属性，无法表达"trip_current ≤ frame_current"、"frame=63 时 grade ∈ {S, H}"等业务规则。
  - **建议**：新增 `attribute_constraint(device_type_id, expression, severity, message)`，支持简单表达式（先用 SymPy/AST 解析，再考虑 OPA/Cedar）。

- **A-P1-2 · `parse_log` 无分区策略**（§1.7 E1）
  - 高并发下半年内单表过亿条，索引性能急速下降。
  - **建议**：按 `created_at` 月分区 + 90 天后归档到 `parse_log_archive`；`structured_params` 大字段拆 `parse_log_detail` 子表（按需读）。

- **A-P1-3 · `default_unit_id` vs `default_unit_code` 类型不一致**（行 230 vs 行 262）
  - A5 用 `BIGINT UNSIGNED`，A6 用 `VARCHAR(32)`，连接查询繁琐。
  - **建议**：全部统一为 `default_unit_code VARCHAR(32)`，更易读、便于跨库迁移。

### B 类

- **B-P1-1 · L3 锚点冲突未处理**（§2.3 + §1.4 B1 anchors）
  - 一个输入可能命中多个锚点（如 NSX400N/3300 中 N 既是分断等级也是后缀字母），方案未说明区分逻辑。
  - **建议**：`anchors` 数组里加 `priority` 与 `mutex_group`，同组内只能命中 1 个；命中多个时按 priority 高、出现位置靠后裁决。

- **B-P1-2 · 本体校验降分系数（0.5 / 0.3 / 0.9）主观**（§2.4 行 1034-1038）
  - **建议**：先按建议值上线，W7 末用 ≥100 条 `review_feedback` 做线性回归校准；写在文档"参数自校准"一节，避免长期主观。

### C 类

- **C-P1-1 · 冷启动期 LLM 触发率会远超 15%**（§8 行 1310）
  - W6 之前历史向量库为空（通道 C 失效），W7 才上 LLM 兜底，**前 5 周触发率可能 50%+**，没有对应的 LLM 配额预算。
  - **建议**：
    1. 验收指标分阶段：W5: ≤30%、W8: ≤15%、3 个月稳态: ≤10%；
    2. **W3 提前部署 LLM 服务**仅供离线归纳用，提早暴露工程问题；
    3. §7 硬件基线给出 LLM 配额成本估算（按云 API 兜底场景）。

- **C-P1-2 · 人审 17h 估算偏乐观**（§4.5 行 1177-1188）
  - 模板骨架审核 1-3 min/条假设审核员领域熟悉；离群数据 30s/条对复杂离群（如 NM1-125 vs NM1S-125）不够。
  - **建议**：估算改为 30-40h ≈ 5-7 人天；并配置"专家高优先级队列（模板/离群）"和"标注员普通队列（值/字段）"。

### D 类

- **D-P1-1 · 路线图 W2 与 L3 进度脱节**（§6 行 1251-1272）
  - W2 末"L3 段位解析 + 10 模板"，但 L3 依赖 `slot_lookup` 数据；而 `slot_lookup` 在 W4 末才入库。**意味着 W2 必须人工写 ~50 条 `slot_lookup`** 才能跑通 demo。
  - **建议**：在路线图明确"W1 末手工录入 50 条 slot_lookup（NM1 全 + NSX 头部 + TMax 头部）配合 W2 的 10 模板"，避免 W2 末交付不出 demo。

---

## 4 · P2 · 可后续优化（5 条，不阻塞 W1-W8）

| ID | 一句话 | 位置 |
|:---|:---|:---|
| A-P2-1 | `history_record` 增 `embedding_model_version` 字段，支持 Faiss 索引平滑切换 | §1.7 E3 + §1.10 |
| A-P2-2 | 多套权重源（`keyword_index.weight` / `manufacturer.weight` / `series.weight`）合成口径文档化 | §1.6 D1 + §1.3 A1/A4 |
| B-P2-1 | L4"描述交叉验证"细节展开（描述段权重 0.6、slot 权重 1.0、冲突写入 conflicts 不直接覆盖） | §2.4 行 1028 |
| C-P2-1 | S2 频次阈值 ≥3 偏低，建议 `max(3, 总样本 × 0.001)` 防 OCR 噪声入本体 | §4.1 S2 |
| D-P2-1 | 监控告警体系增"按系列精度"视图（聚合精度会掩盖 NM1=98% 但 NSX=70% 的问题） | §8 |
| D-P2-2 | 管理接口加审计日志表 `admin_audit_log`（操作人/时间/前后 JSON） | §5.2 |

---

## 5 · 优先级总览矩阵

| ID | 严重度 | 类别 | 一句话 | 估算修订工时 |
|:---|:---|:---|:---|:---|
| A-P0-1 | P0 | 架构 | `slot_lookup.context_key` 加 hash 列 | 2h（DDL+代码）|
| A-P0-2 | P0 | 架构 | `model_template` 加 version/status/traffic_ratio | 4h |
| A-P0-3 | P0 | 架构 | `slot_def.lookup_table` 加约束或字典表 | 3h |
| B-P0-1 | P0 | 流水线 | L1 噪声剥离与段分离顺序调整 | 1h |
| B-P0-2 | P0 | 流水线 | LLM 触发加分歧度判据 | 2h |
| B-P0-3 | P0 | 流水线 | L4 加 tie-break 规则 | 2h |
| C-P0-1 | P0 | 工具链 | 模板归纳加最小样本阈值 + 黑名单 | 4h |
| C-P0-2 | P0 | 工具链 | 数据增强补语义级规则 | 6h |
| D-P0-1 | P0 | 运维 | 反馈闭环加两阶段提交 + 防污染 | 8h |
| D-P0-2 | P0 | 运维 | 模板灰度发布字段 + 路由 | 8h |
| **P0 合计** | | | | **40h ≈ 5 人天** |
| A-P1-1 ~ D-P1-2 | P1 | — | 共 8 条 | 约 30h |
| A-P2-1 ~ D-P2-2 | P2 | — | 共 6 条 | 约 15h |

---

## 6 · 建议的方案修订路径

> 不重写整份方案，按以下 3 步增量修订：

1. **第 1 轮（启动前 1 天）**：在原方案文档对应节号加"修订说明"小节，吸收 P0 共 10 条
   - 重点产出：A-P0-1 ~ D-P0-2 的 DDL/伪代码片段、L1/L2/L4 的修订表
   - 同步刷新：§6 路线图（W1 末加"50 条 slot_lookup 手工录入"）、§8 验收指标（LLM 触发率分阶段）
2. **第 2 轮（W2 末）**：补 P1（A-P1-1 ~ D-P1-2）
   - 重点产出：`attribute_constraint` 表设计、`parse_log` 分区方案、冷启动 LLM 配额预算
3. **第 3 轮（W6 上线前）**：补 P2 + 再做一次 review

---

## 7 · 我可以接着做的事（待你选择）

A. 按本评审输出**修订版方案文档**（针对 P0 直接给出新章节内容、SQL diff、流程图修改）
B. 单独抽 P0 中某 1-2 条做**深度方案设计**（如 D-P0-1 反馈闭环防污染的完整流程图 + DDL）
C. 直接产出**基于修订后方案的 W1 SQL 初始化文件**（init.sql + seed_dicts.sql 雏形）
D. 暂停修订，先把这份评审打印给团队评审，下周再继续

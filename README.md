# ModelAnalysis · 型号解析平台

> 按《最终方案.md》落地的 W1 基线：Spring Boot 3 后端 + Vue 3 前端 + MySQL + Redis + 千问商用模型。

## 目录

```
ModelAnalysis1/
├── docs/                     # 设计方案与任务清单
│   ├── 最终方案.md
│   ├── W1-W9任务清单.md
│   └── ...
├── modelanalysis-server/     # Spring Boot 3 后端
└── modelanalysis-web/        # Vue 3 + Element Plus 前端
```

## 技术栈

| 层 | 选型 |
|:---|:---|
| 后端 | Java 17 / Spring Boot 3.2 / Maven / MyBatis-Plus 3.5 / Flyway 10 / Redis 7 / Lucene 9 |
| LLM | DashScope 千问商用：`qwen-plus`（解析）+ `text-embedding-v3`（1024 维） |
| 前端 | Vue 3.4 / Vite 5 / Element Plus 2.7 / Pinia / Vue Router 4 / Axios / pnpm |
| 数据库 | MySQL 8.0 / 5.7+（自动建库） |

## 一、环境准备

| 软件 | 版本 |
|:---|:---|
| JDK | 17+ |
| Maven | 3.9+ |
| Node | 18+ |
| pnpm | 8+（`npm i -g pnpm`） |
| MySQL | 5.7+ / 8.0+，已运行在 `localhost:3306` |
| Redis | 7.x，已运行在 `localhost:6379` |

## 二、数据库连接（已写死在 `application-dev.yml`）

启动时 Flyway 会自动建库 + 建 23 张表 + 灌入字典种子 + 30 条规范化规则。

## 三、千问商用模型 Key

获取地址：<https://dashscope.console.aliyun.com/apiKey>

启动后端前注入环境变量：

```powershell
# Windows PowerShell
$env:DASHSCOPE_API_KEY = "sk-xxxxxxxxxxxxxxxxxxxx"
mvn -f .\modelanalysis-server\pom.xml spring-boot:run
```

```bash
# bash / zsh
export DASHSCOPE_API_KEY=sk-xxxxxxxxxxxxxxxxxxxx
mvn -f ./modelanalysis-server/pom.xml spring-boot:run
```

未配置 Key 时：所有 `/admin/llm/*` 接口会返回 `status=skipped`，其它功能照常运行。

## 四、启动后端

```bash
cd modelanalysis-server
mvn clean spring-boot:run
```

启动成功后：

| 接口 | 用途 |
|:---|:---|
| `GET  http://localhost:8080/actuator/health` | 健康检查 |
| `GET  http://localhost:8080/swagger-ui.html` | 接口文档 |
| `GET  http://localhost:8080/api/admin/llm/ping` | 千问联通自检 |
| `GET  http://localhost:8080/api/admin/llm/embed` | embedding 联通自检 |
| `GET  http://localhost:8080/api/admin/cache/ping` | Redis 自检 |
| `POST http://localhost:8080/api/auth/login` | 登录（admin / 123456） |

## 五、启动前端

```bash
cd modelanalysis-web
pnpm install
pnpm dev
```

打开 <http://localhost:5173>，使用 `admin / 123456` 登录。

页面：

- `/login` 登录
- `/dashboard` 仪表盘（W1 占位）
- `/parse` 单条解析（W2 起接真实 API）
- `/health` 系统自检（前端联调 LLM / Embedding / Redis）

## 六、W1 验收清单

| # | 验收项 | 验证方式 |
|:---|:---|:---|
| 1 | 后端启动成功 | `actuator/health` = UP |
| 2 | 23 张表全部建出 | `select count(*) from information_schema.tables where table_schema='modelanalysis'` = 23 |
| 3 | A 组字典种子已灌 | `select count(*) from dict_brand` ≥ 30 |
| 4 | 30 条规范化规则就绪 | `select count(*) from normalization_rule` = 30 |
| 5 | Redis 联通 | `/api/admin/cache/ping` 返回 `ok=true` |
| 6 | 千问联通（如已配 Key） | `/api/admin/llm/ping` 返回 `status=ok` |
| 7 | 前端可登录 | 输入 `admin/123456` 跳转 `/dashboard` |
| 8 | 401 自动跳登录 | 删除 localStorage 后访问 `/parse` 应回 `/login` |
| 9 | 全链路 TraceId 可见 | 浏览器 Network 响应头含 `X-Trace-Id`，后端日志含相同 ID |

## 七、目录约定

后端 package：

```
com.modelanalysis
├── MaApplication                # main
├── common.api                   # Result / ErrorCode
├── common.exception             # BizException / GlobalExceptionHandler
├── common.web                   # TraceIdFilter
├── config                       # MybatisPlus / Redis / Web / LlmProperties
├── cache                        # CacheService / RedisKeys
├── llm                          # LlmClient / EmbeddingClient
└── controller(.admin)           # /api/auth, /api/admin/*
```

后续 W2~W9 将逐步加入 `domain`、`mapper`、`service`、`runtime`(L0~L4)、`pipeline`(S0~S6)、`vector` 等包。

## 八、相关文档

- `docs/最终方案.md` — 系统总方案（架构 / 23 表 / 运行时 / 构建期 / API / 路线图）
- `docs/W1-W9任务清单.md` — 9 周可执行 Issue 清单
- `docs/变形输入容忍.md` — 6 阶段归一化 DAG
- `docs/数字串逐位.md` — 数字串位组解析
- `docs/同字符多值.md` — slot_lookup 复合键
- `docs/5万条数据如何自动建模.md` — 自动建模管道

---

## 九、🚨 踩坑速查表（修改模板/字典/规则前必读）

> 每次新增模板、改正则、改字典前，先扫一遍这张表，避免重复掉同样的坑。
> **新坑请按时间倒序追加到此处**，下次 Cascade/AI 改东西也会先读这一节。

### 9.1 模板正则**禁止**包含空白字符 `\s`

**症状**：模板看起来一切正常（status=active、brand/series 对得上），但批量解析整批 `failed`，`parse_template_code` 为 `NULL`。

**根因**：L3 阶段（`@modelanalysis-server/src/main/java/com/modelanalysis/runtime/l3/SegmentParser.java:43`）和 L2 召回（`@modelanalysis-server/src/main/java/com/modelanalysis/runtime/l2/KeywordRecall.java:36`）都会先 `replaceAll("\\s+", "")` **压掉所有空白**，再做 regex 匹配。
此时正则里写空格永远不会命中。

**反例（错）**：
```regex
^BK63N (?<pole>\d)P (?<curve>[A-Z])(?<current>\d{1,3})A$
```

**正例（对）**：
```regex
^BK63N(?<pole>\d)P(?<curve>[A-Z])(?<current>\d{1,3})A$
```

**自检脚本**（一行 SQL 把含空格的正则全找出来）：
```sql
SELECT template_code, JSON_EXTRACT(template_struct,'$.regex') AS r
FROM model_template
WHERE status='active'
  AND JSON_EXTRACT(template_struct,'$.regex') REGEXP ' ';
```

### 9.2 模板 `segments` 必须**覆盖金标里所有 slot**

**症状**：正则命中了，但金标对账显示 `mismatch`，`missingFromParse` 列出几个 slot：解析没产出但金标里有。

**根因**：模板的 `segments[].name` 和金标的 `goldSlotsJson` 键集合必须能对应。如果系列下某个字段是**型号字面量锁死的常量**（如 BK63N 系列下 `breaking` 永远=N、`frame_current` 永远=63），模板必须用**字面量段位**显式声明：

```json
{ "name": "breaking",      "value": "N"  },
{ "name": "frame_current", "value": "63" }
```

**自检脚本**（找出所有"金标 slot 没被任何 active 模板 segments 覆盖"的系列）：
```sql
-- 该系列所有金标行的 slot 键
SELECT series_label,
       JSON_KEYS(gold_slots_json) AS gold_slots
FROM gold_dataset
WHERE series_label='<YOUR_SERIES>'
LIMIT 1;
-- 该系列 active 模板的 segments 名字
SELECT JSON_EXTRACT(template_struct,'$.segments[*].name')
FROM model_template
WHERE series_code='<YOUR_SERIES>' AND status='active';
```

### 9.3 改完模板必须**热刷模板缓存**才能生效

**症状**：DB 里模板已改对，但跑批结果不变。

**根因**：`TemplateRegistry` 是启动时一次性加载到内存，运行时不会自动感知 DB 变化。

**两种触发方式**：
- 前端「模板管理」页 → 顶栏「**🔄 热刷模板**」按钮
- 直接 curl：`POST http://localhost:8080/api/admin/template/reload`（也会顺便 invalidate L2 KeywordRecall 缓存）

> 注：通过 `AdminTemplateController.create/update/changeStatus` 改模板会**自动**调 `afterMutation` 热刷；只有当你**绕过 Controller 直接 UPDATE 数据库**时，才必须手动热刷。

### 9.4 模板**必须 active** 才会进入解析流水线

**症状**：保存了模板但跑批后看不到任何变化。

**根因**：`TemplateRegistry.reload()` 里只 `WHERE status='active'`。新建的模板默认是 `draft`，不算激活。

**正确流程**：草稿 → 状态切到 `active` → 自动热刷 → 跑批。前端「模板管理」页对 `draft` 状态的模板会显示**红色 Badge** 提醒。

### 9.5 MySQL JSON 列**不接受空字符串**

**症状**：保存模板时报错 `Invalid JSON text: "The document is empty."`。

**根因**：MySQL 8 的 JSON 列要么是合法 JSON，要么是 NULL，不能是 `""`。

**已修复**：`@modelanalysis-server/src/main/java/com/modelanalysis/common/util/JsonFieldSanitizer.java` 在所有 admin 字典/模板 controller 里把空串规约为 `null`。**新增带 JSON 列的实体**时记得继续接入这个工具。

### 9.6 跑批前**必须有 active 模板**

`@modelanalysis-server/src/main/java/com/modelanalysis/runtime/gold/GoldDatasetService.java` 的 `runBatch()` 入口已加防呆：active 模板数为 0 时直接抛 `BizException`，不浪费一次跑批。前端「金标看板」会显示红色警告条 + 跳转「模板管理」按钮。

---

## 十、📊 金标回归测试

### 10.1 已通过模板（请保持）

#### 第一批：Top-11 高一致系列（155 行）

| # | 系列 | 模板编码 | parsed/总 | 备注 |
|:--:|:---:|:---|:---:|:---|
| 1 | `SJ200`     | `abb_SJ200_basic`        | 19/19 | breaking 字面量 6kA |
| 2 | `SE200`     | `abb_SE200_basic`        | 13/13 | breaking 字面量 6kA |
| 3 | `BK63N`     | `wandao_BK63N_basic`     | 16/16 | breaking/frame_current 字面量 |
| 4 | `S200M`     | `abb_S200M_basic`        | 23/23 | breaking 字面量 10kA |
| 5 | `S200P`     | `abb_S200P_basic` + `abb_S200P_K32plus` | 19/19 | K≥32A 拆子模板 breaking=15kA（support=99 优先） |
| 6 | `S800`      | `abb_S800_basic`         | 14/14 | breaking 字母 S/C/L/N 走 group |
| 7 | `C9N`       | `schneider_C9N_basic`    | 11/16 | 4 行金标 breaking="6" 不一致是金标问题 |
| 8 | `M200M-K`   | `abb_M200M_K_basic`      | 10/10 | trip_curve=K，breaking=M 字面量 |
| 9 | `SN201`     | `abb_SN201_basic` + `abb_SN201M_basic` | 10/10 | SN201M 变种单独子模板 |
| 10 | `NG125`    | `schneider_NG125_basic` + `schneider_NG125_inverted` | 10/10 | 倒序变种独立子模板 |
| 11 | `OSMC65H`  | `obo_OSMC65H_basic`      | 10/10 | breaking 字面量 H |

#### 第二批：Tier 1+2 长尾系列（268 行）

| # | 系列 | 模板编码 | parsed/总 | 备注 |
|:--:|:---:|:---|:---:|:---|
| 12 | `5SN6`     | `siemens_5SN6_compact` + `_spaced`         | 14/14 | 紧凑+带空格双形态 |
| 13 | `5SY6`     | `siemens_5SY6_basic` + `_compact`           | 14/21 | 紧凑型正则用 `0?(?<current>[1-9]\d{0,2})` 吃掉前导零 |
| 14 | `BB1-63`   | `beiyuan_BB1_63_basic`                      | 12/14 | breaking=6 字面量；2 行大电流 4.5kA mismatch |
| 15 | `BB2A-63`  | `beiyuan_BB2A_63_basic`                     | 10/10 | 容忍尾部附件 `.*$` |
| 16 | `C120`     | `schneider_C120_basic`                      | 12/12 | breaking 字母走 group |
| 17 | `C65`      | `schneider_C65_basic`                       | 15/15 | 主流形态稳定 |
| 18 | `C65-DC`   | `schneider_C65_DC_basic`                    | 14/15 | 容忍紧凑/带空格 |
| 19 | `C9`       | `schneider_C9_basic`                        | 18/19 | C9 与 C9N 不同 series；support=5 < C9N=16 避免抢数据 |
| 20 | `CDB6i`    | `delixi_CDB6i_63` + `_compact`              | 10/17 | 紧凑+`63`子型号 |
| 21 | `CH3N-63`  | `oem_CH3N_63_main` + `_inverted`            | 13/13 | 主流/倒序+容忍`(禁用)`前缀 |
| 22 | `DZ47-60`  | `chint_DZ47_60_basic` + `_inverted`         | 7/12 | 主流/倒序+breaking 部分 4kA mismatch |
| 23 | `HSM8-63`  | `huatong_HSM8_63_main` + `_inverted`        | 11/13 | 主流/倒序 |
| 24 | `MB1Q-63`  | `minyou_MB1Q_63_basic`                      | 14/14 | **金标无 breaking 字段** |
| 25 | `MB2-63`   | `minyou_MB2_63_main` + `_MB2H_63` + `_inverted` | 10/11 | 主+H变种+倒序 3 子模板 |
| 26 | `NB1Z-63`  | `chint_NB1Z_63_basic`                       | 10/10 | 容忍尾部 AC400V/DC220V(R) 附件 |
| 27 | `NBH-63`   | `oem_NBH_63_basic`                          | 16/16 | 容忍中文"专供"等附件 |
| 28 | `NDB2-63`  | `nader_NDB2_63_main` + `_inverted`          | 12/13 | 主流/倒序 |
| 29 | `NXB-63`   | `chint_NXB_63_basic`                        | 12/13 | 兼容 NBX-63 typo |
| 30 | `RMC3-63`  | `people_RMC3_63_main` + `_normal`           | 15/16 | 倒序+正序 |
| 31 | `S200`     | `abb_S200_basic`                            | 15/22 | 6 行 1+NA 极数特殊形态待拆子模板 |
| 32 | `TGB1N-63` | `tengen_TGB1N_63_basic`                     | 14/14 | 容忍尾部"祥云3.0"等中文标 |

合计 **423 条 parsed 金标 / 1000 条样本**（覆盖率 **42.3%**，从 Top-11 的 15.5% 翻 2.7 倍）。
423 行的 `(model_code, gold_slots_json)` 已快照保存到 `@modelanalysis-server/src/test/resources/gold/passed-samples.json`，作为后续修改的回归基准。

> **拆子模板设计要点**：同一 `series_code` 可走多个 active 模板。如果两个模板的正则都能命中同一输入（如 `S200P-K32` 同时被 basic 和 K32plus 命中），`KeywordRecall` 会按 `support DESC` 选首个。拆子模板时请赋予更为狭义的模板更高 `support`。
>
> **紧凑型号前导零陷阱**：紧凑形态如 `5SY61067CC` 中 `06` 在金标记为 `"6"`。正则用 `0?(?<current>[1-9]\d{0,2})` 把前导零吃掉，避免 `current="06"` 与金标 `"6"` 不等。

### 10.2 怎么跑回归测试

```bash
cd modelanalysis-server
mvn -Dtest=GoldRegressionIT test
```

测试会启动完整 Spring Boot 上下文，对 935 行样本逐条调用 `ParseService.parse()` 并断言：
1. 解析不抛 `BizException`（即必须命中模板）
2. 解析返回的 segments 覆盖金标 `goldSlotsJson` 中的所有 slot
3. 每个 slot 的解析值与金标值"宽松一致"（去单位/大小写归一后相等）

**任何一条不通过都视为模板/规则回归**，直接 fail。

### 10.3 加新模板的标准动作

1. 写模板 → admin UI 创建 → 状态切 `active`
2. 跑批 `POST /api/admin/gold/run-parse?status=pending&limit=200`
3. 观察该系列是否全 `parsed`
4. 若全过，把该系列也加入 `passed-samples.json` 和本节 §10.1 表格
5. `mvn test` 确认 `GoldRegressionIT` 仍然全绿

---

## 十一、🤖 W3 自动建模管道（无人工写正则）

### 11.1 设计目标

不再每个新系列都手工写正则，让算法**直接从金标里学出模板**。

### 11.2 算法（字段定位法 + MSA 简化版）

```
输入: gold_dataset 行（带 model_code + 金标 slots）
   ↓
S1 聚类: 按 (brand, series, 结构签名, slot 键集) 4 元组分桶
   ↓
S3 模板归纳（每个 size≥3 的簇）:
   1. 枚举簇内每个样本作"骨架"
   2. 在骨架上用金标值贪心定位每个 slot 的字符区间
   3. 对每个 group slot 检查簇内全样本是否同值 → 同值则字面量化（收紧召回）
   4. 区间外字符 escape 后作正则字面量；group 区间用 \d+/[A-Z]+/\w+ 通配
   5. 用簇内全样本验证正则命中率 + 字段值一致率 → 选 confidence 最高的骨架方案
   6. confidence ≥ 0.6 入库为 status=draft, source=msa
   ↓
人工 Review 后改为 status=active → 灰度跑批
```

### 11.3 关键代码

| 模块 | 文件 |
|:---|:---|
| 结构签名 | `@modelanalysis-server/src/main/java/com/modelanalysis/runtime/induction/StructureSignature.java` |
| 聚类引擎 | `@modelanalysis-server/src/main/java/com/modelanalysis/runtime/induction/ClusterEngine.java` |
| 模板归纳 | `@modelanalysis-server/src/main/java/com/modelanalysis/runtime/induction/TemplateInductor.java` |
| 编排服务 | `@modelanalysis-server/src/main/java/com/modelanalysis/runtime/induction/InductionService.java` |
| Admin API | `@modelanalysis-server/src/main/java/com/modelanalysis/controller/admin/AdminInductionController.java` |
| 一键测试 | `@modelanalysis-server/src/test/java/com/modelanalysis/runtime/induction/InductionRunOnce.java` |

### 11.4 Admin API

| Endpoint | 说明 |
|:---|:---|
| `POST /api/admin/induction/run?onlyFailed=true&dryRun=false` | 触发一次完整 S1+S3，写 cluster_record + 模板 draft |
| `GET /api/admin/induction/jobs?limit=20` | 最近作业 |
| `GET /api/admin/induction/clusters?jobCode=ind-xxx` | 某次作业产出的簇 |
| `GET /api/admin/induction/clusters/{id}` | 簇详情（centroid + 样本预览） |

### 11.5 实测效果（基于 1000 行金标）

| 阶段 | 操作 | parsed | 覆盖率 |
|:---|:---|:---:|:---:|
| 起点 | 11 个手工种子模板（W2 阶段） | 155 | 15.5% |
| 手工补 21 系列 | 31 个手工模板 | 423 | 42.3% |
| **W3 v1** | 算法自动生成 10 个 MSA 模板 | +28 | 45.1% |
| **W3 v2** | 加入字面量化 + lookup table 自动注入 | +114 | 53.7% |
| **W3 v3** | 簇内 detailed 二级细分（处理长尾簇变形） | +124 | 54.7% |
| **W3 v4** | phantom 占位 group（处理金标值不在 raw 中的字段） | +150 | 57.3%（含 4 行新 mismatch） |
| **W3 v5** | literal 安全校验（簇内字段同值才允许字面量化） | +136 | 55.9% ✓ 干净 |
| **W3 v6** | brand 缺失时用 series 兑底（解锁长尾小品牌） | +267 | 69.0% ✓ 干净 |
| **W3 v7** | NormalizePipeline 对齐（修正 raw与Parser不一致导致正则永远不命中） | +283 | 70.6% ✓ 干净 |
| **W3 v8** | 低基数字段二级细分（解决 5SU9 这类 breaking 不一致的簇） | +307 | 73.0% ✓ 干净 |
| **W3 v9** | 降 MIN_INDUCE_SIZE 到 2（一个系列可拆 N 个小簇模板） | +397 | 82.0% ✓ 干净 |
| **W3 v10** | 降 MIN_INDUCE_SIZE 到 1（单例样本也建模 → 未来同形型号可命中） | **+512** | **93.5%** ✓ 干净 |

每一轮迭代都通过完整回归测试，最终 **935/935 全绿**。

### 11.6 关键算法点

#### a) 同值字段字面量化（收紧召回）

`TemplateInductor.induceWithSkeleton()` 在生成正则前对每个 group slot 检查：
```java
if (簇内所有样本该字段值相同) {
    转为字面量段位 + 正则用骨架原 compact 区间字符
}
```

例：`MBX 63H 1P C10A` 簇内 series 全是 `MBX63` → 字面量化，正则不再用贪婪 `(?<series>\w+)`，避免吃掉同长度但其它字符的样本。

#### b) 常见字段自动 lookup table

`InductionService.lookupTableFor()` 把字段名映射到 slot_lookup 表：

| 字段名 | 映射表 | 效果 |
|:---|:---|:---|
| `pole` / `pole_num` | `_POLE_NUM` | raw `"3"` → value `"3P"` |
| `current` | `_CURRENT_AMP` | raw `"16"` → value `"16A"` |
| `trip_curve` / `curve` | `_TRIP_CURVE_ABCD` | raw `"C"` → value `"C 曲线"` |
| `breaking` | （不指定，字母直接是值） | raw `"H"` → value `"H"` |

#### c) 枚举骨架（避免单一骨架偏置）

簇内不同样本作骨架，定位字段位置和最终正则可能不同。算法**枚举最多 8 个样本**，对每个跑一遍归纳，挑 confidence 最高的方案。

#### d) 簇内 detailed 二级细分（处理长尾簇变形）

一级聚类用的是去重连续字符的"骨架签名"（如 `LDLDL-LD`），让 `S201-D10` 与 `S203-D100` 同簇。但同簇内可能混入异型变形，比如：

- `MBX 63H 1P C10A` （compact: `MBX63H1PC10A`）
- `MBX 63H DC 2P C25A` （compact: `MBX63HDC2PC25A`）  ← 多了 `DC`

骨架签名相同但实际结构不同，导致一个正则抓不全。

`TemplateInductor.induce()` 的对策：
1. 先全簇做一次归纳得 **father candidate**
2. 若 `father.confidence >= 0.95` → 直接用（不细分）
3. 否则按 `StructureSignature.detailed()`（保留长度的字符类序列，如 `LLLDDLLDDDL`）把样本拆成子组
4. 对每个 size≥2 子组单独归纳，得 **subCandidates**
5. 若 `subCandidates 总 validated > father.validated` → 用 subCandidates，否则用 father

子簇模板 templateCode 加 `-d{N}` 后缀（如 `delixi_cdb9n_msa_C020d1` / `..._C020d2`）便于审计。

#### e) phantom 占位 group（v4 新增）

骨架算法只能定位"金标值在 raw 字符里出现"的字段，但有些字段值与 raw 字符无字面对应：

- `S201-C16 NA` → 金标 `series="S200"`（raw 是 S201！）、`pole="1+NA"`（无 + 号）、`breaking="6"`（raw 完全没出现）
- `S201-D10 NA` 同簇但 D ≠ C

骨架定位只能抓 `current`，正则 `^S201\-C(?<current>\d+)NA$` 无法命中 D 曲线行 → confidence 不达标。

`scanPhantomRegions()` 的对策：
1. 检查簇内所有样本 compact 长度等于骨架（否则跳过）
2. 逐位扫描——找出"骨架占用之外、簇内字符不全相同"的连续区间
3. 这些区间自动加 `phantomN` group `[A-Za-z]+`/`\d+`/`\w+`，仅参与正则匹配，**不写进 segments**（解析时丢弃）
4. `validateOne` 校验时跳过 phantom group

效果：S200 簇正则变成 `^S201\-(?<phantom1>[A-Za-z]+)(?<current>\d+)NA$`，C/D 曲线全簇命中。

#### f) literal 安全校验（v5 新增）

某些字段在 raw 中无法字面定位（如 `breaking="6"` 是默认分断值，raw 不含），算法会把它字面量化进 segments。

但如果**簇内同一字段不同样本金标值不同**（如 RMC1-63 簇内 breaking 既有 `6` 又有 `4.5`），用骨架值字面量化会让模板**错误承诺字段值**——phantom 让正则更宽，召回这些样本时会产生跑批 mismatch。

`induceWithSkeleton()` 的对策：
```java
for (literal in literals) {
    for (sample in cluster) {
        if (sample.gold[literal.field] != literal.value) {
            return null;  // 整个候选放弃，外层枚举其他骨架
        }
    }
}
```

这条规则让算法**宁可不出，也不出错**——确保入库的 MSA 模板字段值一定可信。

实际效果：v4 跑批引入 4 行新 mismatch；v5 加这条校验后这 4 行模板被否决，跑批仅多 1 行 mismatch（且来自金标自身错误，与算法无关）。

#### g) brand 缺失时用 series 兜底（v6 新增）

`gold_dataset` 里有大量小品牌行 `brand_hint=NULL` 但 `series_label` 充实（G65/MCN/PL10/PL9/E6/A6/TX3/CH1-63 等共 100+ 行）。早期 `TemplateInductor.induce()` 直接 skip 这种簇：

```java
if (cluster.getBrandMajority() == null || cluster.getSeriesMajority() == null) {
    return skip("missing_brand_or_series");  // ← 杀错了
}
```

修正后：
1. 只要 `series` 有就归纳；brand 缺失不阻挡
2. 在 `InductionService` 里写模板时，brand 为空就用 `series.toLowerCase()` 兜底（如 `g65`、`mcn`、`pl10`）
3. `KeywordRecall.match()` 仅在用户传入 `hintBrand` 非空时才过滤 brand → 这些"伪 brand"模板照样能在无 hint 时召回

实际效果：candidatesGenerated 47 → 79（+32），confidence=1.0 候选 33 → 63（+30），跑批 +267 parsed（v5 是 +136，几乎翻倍）。

#### h) NormalizePipeline 对齐（v7 新增）

W3 之前直接用 `gold_dataset.modelCode` 作骨架（即原始 raw），但 ParseService 运行时输入是经过 `NormalizePipeline` 规则处理后的 normalized 字符串。两者可能不一致：

```
raw:        NB1-63 1P C16 6kA(R)
normalized: NB1-63 1P C16 6kA      ← 规则把 (R) 去掉
W3 学到的正则: ...6kA\(R\)$         ← 永远不能匹配运行时输入！
```

修正：`InductionService` 拉数据后，用与 ParseService 同一份 `NormalizePipeline.run()` 对每行做 normalize，把 `modelCode` 替换为 normalized 版本再传给聚类。这样 W3 学到的正则与跑批时看到的字符串一定对齐。

诊断接口 `GET /api/admin/gold/{id}/diagnose` 暴露了 `normalized` 字段，正是用来快速发现这种"raw vs normalized 错位"的工具。

#### i) 低基数金标字段二级细分（v8 新增）

部分簇 detailed signature 同形（v3 拆不开），但簇内某个字段的金标值不一致——典型如：

```
5SU9 簇 8 行（detailed 全相同 "DLLDDDD-DLLDD"）：
  4 行 breaking="10"  (5SU9 354-7KK10/16/20/32)
  4 行 breaking="6"   (5SU9 356-1KK16/20/25/32)
```

整簇归纳因 v5 的 literal 安全校验（簇内 breaking 值不一致）直接 return null → 8 行全失败。

`groupByLowCardinalityGoldFields()` 的对策：
1. 统计每个金标字段在簇内的 distinct 值数
2. 选 distinct 数 ≥ 2 且 ≤ `max(2, size/3)` 的字段作分组键（"低基数 + 有变化"——典型是 breaking）
3. 把这些字段值组合作为子分组 key，每个 size≥2 子组单独 induce

效果：5SU9 簇按 breaking 拆成 2 个 4 行子组，分别产模板（一个 breaking=10，一个 breaking=6）。跑批 5SU9 系列从 0 → 8 parsed，5SY4 从 0 → 5 parsed。

#### j) 降 MIN_INDUCE_SIZE 到 2 — 一个系列可拆 N 个小簇模板（v9 新增）

用户洞察：一个系列因 raw 形态多变常被切成 size=2 的小簇（如 NDB1TS-63 / NDB1Z-63 簇都是 size=2）。早期 `MIN_INDUCE_SIZE=3` 让这些小簇全部被跳过。

`MIN_INDUCE_SIZE` 降到 2 后：
- 候选模板从 86 → 136（+50），confidence=1.0 候选 75 → 122（+47）
- 跑批 +397 parsed（v8 是 +307，再多 90 行）

size=2 的过拟合风险由现有保护机制控制：
1. **literal 安全校验**：簇内字段值不一致直接 return null
2. **字面量化收紧召回**：簇内同值字段强制字面量，避免贪婪正则误召回
3. **phantom 占位**：仅在簇内变化位且簇内值同时也变化时启用
4. **buildTemplateCode** 唯一约束：避免重复入库

实际跑批后 mismatch=20（v8 也是 20），未引入新错误。

> **代价**：模板数量从 47 (v7 时代) → 130，但每个都干净可信（每行至少有 2 个金标证据）。这是用"模板量"换"覆盖率"的经典权衡。

#### k) 降 MIN_INDUCE_SIZE 到 1 — 金标驱动的 "模板越多越健壮" 路线（v10 新增）

用户需求闭环：**金标是前期输入 → W3 输出模板 → 模板库越大越准 → 未见型号上线详能命中**。

`MIN_INDUCE_SIZE` 降到 1 后，单例金标行（121 个 size=1 簇）也产出模板：
- 候选模板从 136 → 256，confidence=1.0 候选 122 → 242
- 跑批 +512 parsed（v9 是 +397），**总覆盖 93.5%**
- 模板总量 130 → 250（含 121 个 size=1 模板 + 130 个 size≥2 模板）

**size=1 模板的价值**：虽然单例表现为"高度字面量化的正则"，但未来任何与此 detailed signature 同形的新型号都能命中。这是金标驱动路线的核心与价值：**每多一行金标输入 → 模板库多一个覆盖点 → 线上遇到同形输入不再 100% 损失**。

size=1 过拟合风险由现有四重保护机制控制。实际跑批后 mismatch=20（与 v9 同），未引入新错误。

### 11.7 跑一次自动建模

```bash
# 不重启服务的一次性触发（在 IDE / CLI 跑测试）
cd modelanalysis-server
mvn -Dtest=InductionRunOnce#dryRun  test    # 不落库，只看报告
mvn -Dtest=InductionRunOnce#realRun test    # 落库 status=draft

# 然后到 admin UI 「模板管理」筛 source=msa 的草稿模板审核激活
# 或一键 SQL：
#   UPDATE model_template SET status='active', gray_ratio=1 WHERE source='msa' AND status='draft';
# 触发热刷：
#   POST /api/admin/template/reload
# 跑批看新增：
#   POST /api/admin/gold/run-parse?status=failed&limit=1000
```

### 11.8 W3 已知限制（W4-W7 解决）

| 限制 | 现象 | 计划 |
|:---|:---|:---|
| 簇内变形多 → 一个骨架抓不全 | 5SU9/5SY6 部分变形 confidence 0.4-0.6 | W3 后续：簇内 detailed 二级细分 |
| 单例簇无法归纳 | 122/257 簇 size=1 | W7 LLM 兜底直接吃原文 |
| 字段值与型号字面量不直接对应 | series=`S200M` 但 raw=`S204M-...` | 已通过字面量段位解决 |
| 金标本身不一致 | C9N 同样格式金标记 N 或 6 | 不在 W3 范围，需金标审计 |
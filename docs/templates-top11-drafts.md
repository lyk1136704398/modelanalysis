# Top-11 高一致系列模板草稿

> 基于 `docs/gold-1000-analysis.md`，挑选 mask 一致度 ≥ 70% 的 11 个系列。
> 每个模板预计 5-10 分钟在 admin 后台手工建好；做完后能让金标覆盖率从 0 → ~17%。
>
> **使用步骤**（每个系列）：
>
> 1. 进 `Slot 段位` → 「批量导入」 → 把下面的 slot 表数据粘贴进去
> 2. 进 `模板管理` → 「新建模板」 → 元信息粘贴 → 切到「结构 & 正则」标签 → 把 templateStruct JSON 粘贴
> 3. 切到「正则试算」标签 → 用 examples 里的输入测试 → 全部命中后保存
> 4. 模板状态切换为 `active`
> 5. 进 `金标看板` → 跑批解析 → 确认该系列覆盖率提升

---

## 共享 slot 表（建一次即可，多个模板复用）

### `_POLE_NUM` 极数（数字 → XP）

```
tableName: _POLE_NUM
1,1P,1,P
2,2P,2,P
3,3P,3,P
4,4P,4,P
```

### `_TRIP_CURVE_ABCD` 脱扣曲线

```
tableName: _TRIP_CURVE_ABCD
A,A 曲线,,
B,B 曲线,,
C,C 曲线,,
D,D 曲线,,
K,K 曲线,,
Z,Z 曲线,,
```

### `_CURRENT_AMP` 标准电流值（覆盖 1A ~ 125A 主流档位）

```
tableName: _CURRENT_AMP
1,1A,1,A
2,2A,2,A
3,3A,3,A
4,4A,4,A
6,6A,6,A
10,10A,10,A
13,13A,13,A
16,16A,16,A
20,20A,20,A
25,25A,25,A
32,32A,32,A
40,40A,40,A
50,50A,50,A
63,63A,63,A
80,80A,80,A
100,100A,100,A
125,125A,125,A
```

---

## 1️⃣ `SJ200` （ABB · 19 条，mask 100% 一致）

**样例输入**：`SJ201-C10` `SJ201-C16` `SJ201-C20` `SJ204-D63`

```json
{
  "regex": "^SJ20(?<pole>\\d)-(?<curve>[A-Z])(?<current>\\d{1,3})$",
  "segments": [
    { "name": "series",     "value": "SJ200" },
    { "name": "breaking",   "value": "6kA" },
    { "name": "pole",       "groupName": "pole",    "table": "_POLE_NUM" },
    { "name": "trip_curve", "groupName": "curve",   "table": "_TRIP_CURVE_ABCD" },
    { "name": "current",    "groupName": "current", "table": "_CURRENT_AMP", "unit": "A" }
  ]
}
```

| 字段 | 值 |
|:---|:---|
| templateCode | `abb_SJ200_basic` |
| brandCode | `abb` |
| seriesCode | `SJ200` |
| deviceTypeCode | `mcb` |
| signature | `SJ20{P}-{C}{N}` |
| requiredSlots | `["series","pole","trip_curve","current"]` |

---

## 2️⃣ `BK63N` （万高 · 16 条，mask 100% 一致）

**样例输入**：`BK63N 1P C16A` `BK63N 3P D32A`

```json
{
  "regex": "^BK63N (?<pole>\\d)P (?<curve>[A-Z])(?<current>\\d{1,3})A$",
  "segments": [
    { "name": "series",     "value": "BK63N" },
    { "name": "pole",       "groupName": "pole",    "table": "_POLE_NUM" },
    { "name": "trip_curve", "groupName": "curve",   "table": "_TRIP_CURVE_ABCD" },
    { "name": "current",    "groupName": "current", "table": "_CURRENT_AMP", "unit": "A" }
  ]
}
```

| 字段 | 值 |
|:---|:---|
| templateCode | `wandao_BK63N_basic` |
| brandCode | `wandao` |
| seriesCode | `BK63N` |
| deviceTypeCode | `mcb` |
| signature | `BK63N {P}P {C}{N}A` |
| requiredSlots | `["series","pole","trip_curve","current"]` |

---

## 3️⃣ `SE200` （ABB · 13 条，mask 100% 一致）

**样例输入**：`SE201-C10` `SE203-C32`

```json
{
  "regex": "^SE20(?<pole>\\d)-(?<curve>[A-Z])(?<current>\\d{1,3})$",
  "segments": [
    { "name": "series",     "value": "SE200" },
    { "name": "breaking",   "value": "6kA" },
    { "name": "pole",       "groupName": "pole",    "table": "_POLE_NUM" },
    { "name": "trip_curve", "groupName": "curve",   "table": "_TRIP_CURVE_ABCD" },
    { "name": "current",    "groupName": "current", "table": "_CURRENT_AMP", "unit": "A" }
  ]
}
```

| 字段 | 值 |
|:---|:---|
| templateCode | `abb_SE200_basic` |
| brandCode | `abb` |
| seriesCode | `SE200` |
| deviceTypeCode | `mcb` |

---

## 4️⃣ `S200M` （ABB · 23 条，mask 87%）

**样例输入**：`S201M-B6` `S201M-C10` `S203M-B16` `S204M-C16`

```json
{
  "regex": "^S20(?<pole>\\d)M-(?<curve>[A-Z])(?<current>\\d{1,3})$",
  "segments": [
    { "name": "series",     "value": "S200M" },
    { "name": "breaking",   "value": "10kA" },
    { "name": "pole",       "groupName": "pole",    "table": "_POLE_NUM" },
    { "name": "trip_curve", "groupName": "curve",   "table": "_TRIP_CURVE_ABCD" },
    { "name": "current",    "groupName": "current", "table": "_CURRENT_AMP", "unit": "A" }
  ]
}
```

| 字段 | 值 |
|:---|:---|
| templateCode | `abb_S200M_basic` |
| brandCode | `abb` |
| seriesCode | `S200M` |
| deviceTypeCode | `mcb` |

---

## 5️⃣ `S200P` （ABB · 19 条，mask 79%）

**样例输入**：`S201P-D10` `S201P-K10` `S203P-D20A`（注意末尾可选 `A`）

```json
{
  "regex": "^S20(?<pole>\\d)P-(?<curve>[A-Z])(?<current>\\d{1,3})A?$",
  "segments": [
    { "name": "series",     "value": "S200P" },
    { "name": "breaking",   "value": "25kA" },
    { "name": "pole",       "groupName": "pole",    "table": "_POLE_NUM" },
    { "name": "trip_curve", "groupName": "curve",   "table": "_TRIP_CURVE_ABCD" },
    { "name": "current",    "groupName": "current", "table": "_CURRENT_AMP", "unit": "A" }
  ]
}
```

---

## 6️⃣ `S800` （ABB · 14 条，mask 79%）

**样例输入**：`S801S-C16` `S803C-D80` `S804C-C125`
（`S80X` 中 X = 极数；中间字母 `S/C/L` 是分断等级；后面 `-` 后是 `[curve][current]`）

```json
{
  "regex": "^S80(?<pole>\\d)(?<break>[SCLN])-(?<curve>[A-Z])(?<current>\\d{1,3})$",
  "segments": [
    { "name": "series",     "value": "S800" },
    { "name": "pole",       "groupName": "pole",    "table": "_POLE_NUM" },
    { "name": "breaking",   "groupName": "break",   "table": "S800_BREAKING" },
    { "name": "trip_curve", "groupName": "curve",   "table": "_TRIP_CURVE_ABCD" },
    { "name": "current",    "groupName": "current", "table": "_CURRENT_AMP", "unit": "A" }
  ]
}
```

**专属 slot**：

```
tableName: S800_BREAKING
S,标准型(36kA),36,kA
C,经济型(25kA),25,kA
L,高分断(50kA),50,kA
N,通用(15kA),15,kA
```

---

## 7️⃣ `C9N` （施耐德 · 16 条，mask 88%）

**样例输入**：`C9N 1P C16A 6kA` `C9N 3P D32A 10kA`

```json
{
  "regex": "^C9N (?<pole>\\d)P (?<curve>[A-Z])(?<current>\\d{1,3})A (?<break>\\d{1,2})kA$",
  "segments": [
    { "name": "series",     "value": "C9N" },
    { "name": "pole",       "groupName": "pole",    "table": "_POLE_NUM" },
    { "name": "trip_curve", "groupName": "curve",   "table": "_TRIP_CURVE_ABCD" },
    { "name": "current",    "groupName": "current", "table": "_CURRENT_AMP", "unit": "A" },
    { "name": "breaking",   "groupName": "break",   "table": "_BREAKING_KA",   "unit": "kA" }
  ]
}
```

**新共享 slot**：

```
tableName: _BREAKING_KA
4.5,4.5kA,4.5,kA
6,6kA,6,kA
10,10kA,10,kA
15,15kA,15,kA
20,20kA,20,kA
25,25kA,25,kA
36,36kA,36,kA
50,50kA,50,kA
```

---

## 8️⃣ `M200M-K` （ABB · 10 条，mask 80%）

**样例输入**：`M201M-K16` `M203M-K40` `M203M-K50`

```json
{
  "regex": "^M20(?<pole>\\d)M-K(?<current>\\d{1,3})$",
  "segments": [
    { "name": "series",     "value": "M200M-K" },
    { "name": "trip_curve", "value": "K" },
    { "name": "pole",       "groupName": "pole",    "table": "_POLE_NUM" },
    { "name": "current",    "groupName": "current", "table": "_CURRENT_AMP", "unit": "A" }
  ]
}
```

---

## 9️⃣ `SN201` （ABB · 10 条，mask 70%）

**样例输入**：`SN201-C16` `SN201-C20` `SN201-D32`
（SN201 系列固定为 1 极）

```json
{
  "regex": "^SN201-(?<curve>[A-Z])(?<current>\\d{1,3})$",
  "segments": [
    { "name": "series",     "value": "SN201" },
    { "name": "pole",       "value": "1P" },
    { "name": "trip_curve", "groupName": "curve",   "table": "_TRIP_CURVE_ABCD" },
    { "name": "current",    "groupName": "current", "table": "_CURRENT_AMP", "unit": "A" }
  ]
}
```

---

## 🔟 `NG125` （施耐德 · 10 条，mask 70%）

**样例输入**：`NG125N 3P C100A` `NG125H 4P D80A` `NG125L 1P C25A`

```json
{
  "regex": "^NG125(?<break>[NHL]) (?<pole>\\d)P (?<curve>[A-Z])(?<current>\\d{1,3})A$",
  "segments": [
    { "name": "series",     "value": "NG125" },
    { "name": "breaking",   "groupName": "break",   "table": "NG125_BREAKING" },
    { "name": "pole",       "groupName": "pole",    "table": "_POLE_NUM" },
    { "name": "trip_curve", "groupName": "curve",   "table": "_TRIP_CURVE_ABCD" },
    { "name": "current",    "groupName": "current", "table": "_CURRENT_AMP", "unit": "A" }
  ]
}
```

```
tableName: NG125_BREAKING
N,标准型(25kA),25,kA
H,高分断(36kA),36,kA
L,超高分断(50kA),50,kA
```

---

## 1️⃣1️⃣ `OSMC65H` （OBO · 10 条，mask 90%）

**样例输入**：`OSMC65H 3P D63A` `OSMC65H 4P C16A`

```json
{
  "regex": "^OSMC65H (?<pole>\\d)P (?<curve>[A-Z])(?<current>\\d{1,3})A$",
  "segments": [
    { "name": "series",     "value": "OSMC65H" },
    { "name": "breaking",   "value": "10kA" },
    { "name": "pole",       "groupName": "pole",    "table": "_POLE_NUM" },
    { "name": "trip_curve", "groupName": "curve",   "table": "_TRIP_CURVE_ABCD" },
    { "name": "current",    "groupName": "current", "table": "_CURRENT_AMP", "unit": "A" }
  ]
}
```

---

## 操作建议顺序

为了最小化重复劳动，建议按以下顺序操作：

**Step 1** · 共享 slot 表（一次性）

进 `Slot 段位` → 批量导入：`_POLE_NUM` / `_TRIP_CURVE_ABCD` / `_CURRENT_AMP` / `_BREAKING_KA`

**Step 2** · 字典 brand / series

进 `品牌字典` 把这 5 个品牌建好（如尚未建）：

```
abb       施耐德          → ABB        / Asea Brown Boveri
schneider                 → schneider  / Schneider Electric
wandao                    → wandao     / 万高
obo                       → obo        / OBO
```

进 `系列字典` 把 11 个系列建好（brand/deviceType 选好，caseSensitive 全部打开 ✓）

**Step 3** · 11 个模板

按上面 11 个 section 顺序，逐个建模板 → 状态切到 active。

**Step 4** · 跑金标批解析

进 `金标看板` → 「跑批解析」→ 选 `pending` → limit 1000 → 等 5-30 秒 → 看 `parsed` 数字蹦到 ~150-180。

**预期效果**：参考 `docs/gold-1000-analysis.md`，11 个 Top 系列共 165 条样本（占 16.5%），实际 parsed 应在 130-160 区间（部分会因为长尾子模式落到 mismatch）。

---

## 后续路径

- 第二批 14 个 🟡 系列（`C9` `5SY6` `S200` `RMC3-63` …）：每系列拆 2-3 个子模板
- 长尾 164 个系列 + 头部不一致 → 走 L2 模糊召回 + L4 LLM 兜底
- 字段缺失（voltage / trip_curve / rcd_pole 在金标里 100% 空缺）→ 解析端可以输出，但不参与对账扣分

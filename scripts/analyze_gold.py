"""按系列分桶分析金标 xlsx，输出 markdown 报告供建模板参考。

功能：
1) 解析 docs/微型断路器-1000.xlsx
2) 按 `系列` 列分桶（含 `物料名称` 括号补救）
3) 每个系列：样本量、model_code 示例、各 slot 分布、推断的字符模板（mask）
4) 输出 docs/gold-1000-analysis.md

零外部依赖，仅标准库。
"""
from __future__ import annotations

import os
import re
import sys
import zipfile
from collections import Counter, defaultdict
from xml.etree import ElementTree as ET

NS = {"main": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}


def _col_letter_to_index(letter: str) -> int:
    n = 0
    for ch in letter:
        if ch.isalpha():
            n = n * 26 + (ord(ch.upper()) - ord("A") + 1)
    return n - 1


def parse_xlsx(path: str):
    with zipfile.ZipFile(path) as zf:
        shared: list[str] = []
        if "xl/sharedStrings.xml" in zf.namelist():
            tree = ET.parse(zf.open("xl/sharedStrings.xml"))
            for si in tree.getroot().findall("main:si", NS):
                texts = [t.text or "" for t in si.findall(".//main:t", NS)]
                shared.append("".join(texts))

        rows: list[list[str]] = []
        for _, elem in ET.iterparse(zf.open("xl/worksheets/sheet1.xml"), events=("end",)):
            tag = elem.tag.split("}")[-1]
            if tag != "row":
                continue
            row_data: dict[int, str] = {}
            for c in elem.findall("main:c", NS):
                ref = c.attrib.get("r", "")
                col_letters = "".join(ch for ch in ref if ch.isalpha())
                col_idx = _col_letter_to_index(col_letters)
                t = c.attrib.get("t", "n")
                v = c.find("main:v", NS)
                inline = c.find("main:is", NS)
                value = ""
                if t == "s" and v is not None and v.text is not None:
                    idx = int(v.text)
                    if 0 <= idx < len(shared):
                        value = shared[idx]
                elif t == "inlineStr" and inline is not None:
                    inline_texts = [t.text or "" for t in inline.findall(".//main:t", NS)]
                    value = "".join(inline_texts)
                elif v is not None and v.text is not None:
                    value = v.text
                row_data[col_idx] = value
            if row_data:
                width = max(row_data.keys()) + 1
                rows.append([row_data.get(i, "") for i in range(width)])
            elem.clear()
        return rows


def to_mask(s: str) -> str:
    """把 'S803C-D16' → 'A999A-A99'（A=字母,9=数字,其余字符保留）。"""
    out = []
    for ch in s:
        if ch.isdigit():
            out.append("9")
        elif ch.isalpha():
            out.append("A")
        else:
            out.append(ch)
    return "".join(out)


# 物料名称里的括号补救：'小型断路器（C9）' → 'C9'
PAREN_RE = re.compile(r"[（(]([^）)]+)[)）]")


def extract_paren_series(material_name: str) -> str:
    m = PAREN_RE.search(material_name or "")
    return m.group(1).strip() if m else ""


def main():
    src = sys.argv[1] if len(sys.argv) > 1 else r"docs\微型断路器-1000.xlsx"
    out_md = sys.argv[2] if len(sys.argv) > 2 else r"docs\gold-1000-analysis.md"

    rows = parse_xlsx(src)
    if not rows:
        print("(空表)")
        return

    header = rows[0]
    width = max(len(r) for r in rows)
    rows = [r + [""] * (width - len(r)) for r in rows]
    data = rows[1:]

    # 列索引
    COL_NAME, COL_MODEL, COL_SERIES = 0, 1, 2
    COL_BREAK, COL_FRAME, COL_POLE, COL_CURRENT = 3, 4, 5, 6

    # 用「系列」列分桶；空系列退回到从物料名称里抽括号
    buckets: dict[str, list[list[str]]] = defaultdict(list)
    name_to_series: dict[str, set[str]] = defaultdict(set)

    for r in data:
        series = r[COL_SERIES].strip()
        if not series:
            series = extract_paren_series(r[COL_NAME]) or "(unknown)"
        buckets[series].append(r)
        # 记录物料名称 ↔ 系列的关联
        name_to_series[r[COL_NAME]].add(series)

    # 排序：按样本量倒序
    sorted_buckets = sorted(buckets.items(), key=lambda kv: -len(kv[1]))

    # 写入 markdown
    md = []
    md.append("# 金标数据集分析 · 微型断路器-1000.xlsx")
    md.append("")
    md.append(f"- 源文件：`{src}`")
    md.append(f"- 总样本量：**{len(data)}** 条")
    md.append(f"- 系列总数：**{len(sorted_buckets)}**")
    md.append("")

    # —— 总览表
    md.append("## 一、Top-30 系列样本量分布")
    md.append("")
    md.append("| Rank | 系列 | 样本量 | 占比 | 物料名称 (Top1) |")
    md.append("|:--:|:---|:--:|:--:|:---|")
    for i, (sname, items) in enumerate(sorted_buckets[:30], start=1):
        cnt = len(items)
        ratio = f"{cnt / len(data) * 100:.1f}%"
        names = Counter(it[COL_NAME] for it in items)
        top_name = names.most_common(1)[0][0] if names else ""
        md.append(f"| {i} | `{sname}` | {cnt} | {ratio} | {top_name} |")
    md.append("")

    md.append(f"> 长尾：剩余 {max(0, len(sorted_buckets) - 30)} 个系列共 {sum(len(v) for _, v in sorted_buckets[30:])} 条样本。")
    md.append("")

    # —— 选择 ≥10 条样本的系列做详细分析
    md.append("## 二、详细分桶（样本量 ≥ 10 的系列）")
    md.append("")
    md.append(f"_共 {sum(1 for _, v in sorted_buckets if len(v) >= 10)} 个系列符合条件，建议优先为它们建模板。_")
    md.append("")

    for sname, items in sorted_buckets:
        cnt = len(items)
        if cnt < 10:
            continue
        md.append(f"### · `{sname}` （{cnt} 条）")
        md.append("")

        # 物料名称分布
        names = Counter(it[COL_NAME] for it in items)
        md.append(f"- **物料名称分布**：" + "，".join(f"`{n}`×{c}" for n, c in names.most_common(3)))

        # model_code 示例
        models = [it[COL_MODEL] for it in items if it[COL_MODEL]]
        sample_models = models[: min(8, len(models))]
        md.append(f"- **model_code 样例**：" + " ｜ ".join(f"`{m}`" for m in sample_models))

        # 字符 mask 模式
        masks = Counter(to_mask(m) for m in models)
        md.append(f"- **字符 mask Top-3**：" + "，".join(f"`{m}`×{c}" for m, c in masks.most_common(3)))

        # 各 slot 分布
        def summary(col_idx: int, name: str):
            vals = [it[col_idx] for it in items if it[col_idx]]
            if not vals:
                return f"  - **{name}**：（全空）"
            cnt = Counter(vals)
            total = len(vals)
            top = cnt.most_common(8)
            return f"  - **{name}** ({total}/{len(items)} 非空，{len(cnt)} 唯一值)：" + "，".join(
                f"`{v}`×{c}" for v, c in top
            )

        md.append("- **金标 slot 分布**：")
        md.append(summary(COL_BREAK, "分断"))
        md.append(summary(COL_POLE, "极数"))
        md.append(summary(COL_CURRENT, "额定电流"))
        md.append(summary(COL_FRAME, "壳架电流"))

        # 长度分布
        lens = Counter(len(m) for m in models)
        md.append(
            f"- **model_code 长度分布**："
            + "，".join(f"len{l}×{c}" for l, c in sorted(lens.most_common(5)))
        )

        md.append("")

    # —— 物料名称 ↔ 系列映射检查
    md.append("## 三、物料名称 → 系列 一致性检查")
    md.append("")
    md.append("（同一物料名称对应多个系列时列出，可作为字典清洗参考）")
    md.append("")
    md.append("| 物料名称 | 命中系列数 | 命中系列 |")
    md.append("|:---|:--:|:---|")
    cleaned = sorted(
        ((k, v) for k, v in name_to_series.items() if len(v) > 1),
        key=lambda kv: -len(kv[1]),
    )
    for n, s in cleaned[:20]:
        md.append(f"| {n} | {len(s)} | " + "、".join(sorted(s)) + " |")
    md.append("")

    # —— 建模板优先级建议
    md.append("## 四、建模板优先级建议")
    md.append("")
    md.append("以「样本量 × mask 一致度」打分；mask 越集中，正则越好写，建模板回报越高。")
    md.append("")
    md.append("| Rank | 系列 | 样本量 | 主 mask | 主 mask 占比 | 建议 |")
    md.append("|:--:|:---|:--:|:---|:--:|:---|")

    ranked = []
    for sname, items in sorted_buckets:
        cnt = len(items)
        if cnt < 10:
            continue
        models = [it[COL_MODEL] for it in items if it[COL_MODEL]]
        if not models:
            continue
        masks = Counter(to_mask(m) for m in models)
        top_mask, top_mask_cnt = masks.most_common(1)[0]
        ratio = top_mask_cnt / cnt
        score = cnt * ratio  # 样本量 × 一致度
        ranked.append((score, sname, cnt, top_mask, ratio))

    ranked.sort(reverse=True)
    for i, (score, sname, cnt, mask, ratio) in enumerate(ranked[:25], start=1):
        suggestion = "🟢 强烈建议" if ratio >= 0.7 else ("🟡 可建（mask 较散）" if ratio >= 0.4 else "🔴 mask 不集中，需拆子模板")
        md.append(f"| {i} | `{sname}` | {cnt} | `{mask}` | {ratio * 100:.0f}% | {suggestion} |")
    md.append("")

    # —— 数据问题警示
    md.append("## 五、数据问题警示")
    md.append("")
    empty_series = sum(1 for r in data if not r[COL_SERIES].strip())
    md.append(f"- 系列列空缺：**{empty_series}** 条（已用物料名称括号补救）")
    md.append(f"- 额定电压等级：100% 空缺（建模板时需从 model_code 的电压前缀推断）")
    md.append(f"- 瞬时脱扣特性曲线：100% 空缺（如 `D16` 中的 D 是 trip curve）")
    md.append(f"- 剩余电流保护模块极数：100% 空缺")
    md.append("")
    md.append("> 这意味着：解析器输出的 trip_curve / voltage 字段在金标里没有对照值，")
    md.append("> 需要规约 — 建议把这三列暂时按「不做对账」处理（解析正确不加分、错误也不扣分）。")

    # 写文件
    with open(out_md, "w", encoding="utf-8") as f:
        f.write("\n".join(md))
    print(f"[OK] 报告已生成：{out_md}（{os.path.getsize(out_md)} bytes）")


if __name__ == "__main__":
    main()

"""零依赖 xlsx 解析器（只用 Python 标准库）。
专门用于检视 docs/微型断路器-1000.xlsx 的列结构与样本，方便后续设计入库管线。

用法：
    python scripts/inspect_xlsx.py docs/微型断路器-1000.xlsx
"""
from __future__ import annotations

import sys
import zipfile
from xml.etree import ElementTree as ET
from collections import Counter

NS = {
    "main": "http://schemas.openxmlformats.org/spreadsheetml/2006/main",
}


def _col_letter_to_index(letter: str) -> int:
    n = 0
    for ch in letter:
        if ch.isalpha():
            n = n * 26 + (ord(ch.upper()) - ord("A") + 1)
    return n - 1


def parse_xlsx(path: str):
    with zipfile.ZipFile(path) as zf:
        # 1) sharedStrings
        shared: list[str] = []
        if "xl/sharedStrings.xml" in zf.namelist():
            tree = ET.parse(zf.open("xl/sharedStrings.xml"))
            for si in tree.getroot().findall("main:si", NS):
                # 合并所有 t 节点（含富文本片段）
                texts = [t.text or "" for t in si.findall(".//main:t", NS)]
                shared.append("".join(texts))

        # 2) 第一张表
        sheet_path = "xl/worksheets/sheet1.xml"
        rows: list[list[str]] = []
        for _, elem in ET.iterparse(zf.open(sheet_path), events=("end",)):
            tag = elem.tag.split("}")[-1]
            if tag != "row":
                continue
            row_data: dict[int, str] = {}
            for c in elem.findall("main:c", NS):
                ref = c.attrib.get("r", "")
                # 拆出列字母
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


def main():
    path = sys.argv[1] if len(sys.argv) > 1 else r"docs\微型断路器-1000.xlsx"
    out_path = sys.argv[2] if len(sys.argv) > 2 else r"docs\xlsx_inspect_output.txt"
    out = open(out_path, "w", encoding="utf-8")

    def p(s: str = ""):
        out.write(s + "\n")

    rows = parse_xlsx(path)
    if not rows:
        p("(空表)")
        out.close()
        return
    header = rows[0]
    # 把所有行补齐到相同宽度
    width = max(len(r) for r in rows)
    rows = [r + [""] * (width - len(r)) for r in rows]
    header = rows[0]

    p("=" * 60)
    p(f"文件: {path}")
    p(f"总行数: {len(rows)} (含表头)，列数: {width}")
    p("=" * 60)

    # 列概览
    p("\n[列概览]")
    for i, h in enumerate(header):
        col_vals = [r[i] for r in rows[1:] if r[i] != ""]
        non_empty = len(col_vals)
        unique = len(set(col_vals))
        sample = col_vals[:5]
        p(f"  Col{i:>2}  '{h}'  非空={non_empty}/{len(rows) - 1}  唯一值={unique}  样例={sample}")

    # 前 20 行
    p("\n[前 20 行明细]")
    for i, r in enumerate(rows[: min(21, len(rows))]):
        line = " | ".join((c[:30] + "…") if len(c) > 30 else c for c in r)
        prefix = "Header" if i == 0 else f"  R{i:<4}"
        p(f"{prefix} | {line}")

    # 各列高频值（只看长度<=30 的字符串列）
    p("\n[Top-10 高频值（每列）]")
    for i, h in enumerate(header):
        col_vals = [r[i] for r in rows[1:] if r[i] != ""]
        if not col_vals:
            continue
        cnt = Counter(col_vals)
        top = cnt.most_common(10)
        # 只展示较短的字符串列，否则太长
        if all(len(v) <= 40 for v, _ in top):
            p(f"  Col{i} '{h}':")
            for v, c in top:
                p(f"      {c:>5} × {v}")

    out.close()


if __name__ == "__main__":
    main()

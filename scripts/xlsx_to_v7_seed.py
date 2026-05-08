"""把 docs/微型断路器-1000.xlsx 转成 Flyway V7 种子 SQL。

生成位置：modelanalysis-server/src/main/resources/db/migration/V7__seed_gold_dataset.sql

特点：
- 单文件 INSERT，按 50 行一批 batch insert，部署时一次性入库
- 自动构造 gold_slots_json
- 同时根据系列前缀做 brand_hint 推断（约 35 条规则覆盖头部系列）
- SQL 字符串采用单引号转义（'' 替代 '）

零外部依赖。
"""
from __future__ import annotations

import json
import os
import re
import sys
import zipfile
from xml.etree import ElementTree as ET

# 复用 inspect_xlsx 的解析能力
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


# ============================================================================
# series → brand 推断规则（按前缀匹配，自上而下，命中即返回）
# 来源：基于 docs/gold-1000-analysis.md 的系列分布 + 公开品牌型号资料
# ============================================================================
BRAND_RULES = [
    # ABB
    (re.compile(r"^(S\d{3}|SH200|SN\d|SE\d|SJ\d|SD|S2[\d ]|S8\d|DS\d|GS\d|GSN\d|M\d{3}M-K|DDA\d)", re.I), "abb"),
    # 西门子 Siemens
    (re.compile(r"^5S(Y|N|J|U|P|L)", re.I), "siemens"),
    # 施耐德 Schneider
    (re.compile(r"^(C\d|EZ|EA9|iC\d|iDPN|DPN|NG\d|C120|C65|C60|EASY|iC60)", re.I), "schneider"),
    # 正泰 CHINT
    (re.compile(r"^(NXB|NXC|DZ47|NB\d|NB7|NB8|NL|NM|NXM|NX2|NXR|NM8|NM1|NS|N\d)", re.I), "chint"),
    # 德力西 Delixi
    (re.compile(r"^(CDM|CDB|HDB|HCD|CDL|CDP|CDK)", re.I), "delixi"),
    # 人民 People
    (re.compile(r"^(RMC|RDM|RDL|RD\d)", re.I), "people"),
    # 上联 Shanglian
    (re.compile(r"^(SDA|SDM|SD\d)", re.I), "shanglian"),
    # 天正 Tengen
    (re.compile(r"^(TGB|TG\d|TM\d|TGM)", re.I), "tengen"),
    # 常熟开关 Changshu
    (re.compile(r"^(CM\d|CHM|CK\d|CW\d)", re.I), "changshu"),
    # 北元 Beiyuan
    (re.compile(r"^(BB\d|BBC|BB1|BB2)", re.I), "beiyuan"),
    # 华通 Huatong
    (re.compile(r"^(HSM|HT\d)", re.I), "huatong"),
    # 良信 Nader
    (re.compile(r"^(NDM|NDB|NDL|NDT|NDC|ND\d)", re.I), "nader"),
    # 富士 Fuji
    (re.compile(r"^(BU|BG|BW|BX)", re.I), "fuji"),
    # 三菱 Mitsubishi
    (re.compile(r"^(NF|MV|MO)", re.I), "mitsubishi"),
    # OSMC（一通用前缀）
    (re.compile(r"^(OSM|OS\d)", re.I), "obo"),
    # 名优 / 杂牌
    (re.compile(r"^(MB1|MB2|MB\d|MBX)", re.I), "minyou"),
    # 安川 Anchuan
    (re.compile(r"^(BR[XW]|BRH)", re.I), "anchuan"),
    # 万高 Wandao
    (re.compile(r"^(BK\d|BKN|BKH|BCD)", re.I), "wandao"),
]


def infer_brand(series: str, model: str) -> str:
    if not series:
        series = ""
    for pat, brand in BRAND_RULES:
        if pat.search(series) or pat.search(model or ""):
            return brand
    return ""


def sql_str(s: str | None) -> str:
    """SQL 字符串字面量（单引号转义）。"""
    if s is None or s == "":
        return "NULL"
    return "'" + s.replace("\\", "\\\\").replace("'", "''") + "'"


def main():
    src = sys.argv[1] if len(sys.argv) > 1 else r"docs\微型断路器-1000.xlsx"
    out = sys.argv[2] if len(sys.argv) > 2 else (
        r"modelanalysis-server\src\main\resources\db\migration\V7__seed_gold_dataset.sql"
    )

    rows = parse_xlsx(src)
    if not rows:
        print("(空表)")
        return
    width = max(len(r) for r in rows)
    rows = [r + [""] * (width - len(r)) for r in rows]
    data = rows[1:]

    COL_NAME, COL_MODEL, COL_SERIES = 0, 1, 2
    COL_BREAK, COL_FRAME, COL_POLE, COL_CURRENT = 3, 4, 5, 6
    COL_VOLTAGE, COL_CURVE, COL_RCD = 7, 8, 9

    PAREN_RE = re.compile(r"[（(]([^）)]+)[)）]")

    src_basename = os.path.basename(src)
    lines: list[str] = []

    lines.append("-- ============================================================================")
    lines.append(f"-- V7 gold_dataset 种子数据：来自 {src_basename}")
    lines.append("-- 1000 条真实物料，作为端到端解析对账金标")
    lines.append("-- 由 scripts/xlsx_to_v7_seed.py 生成，请勿手工修改本文件")
    lines.append("-- ============================================================================")
    lines.append("")

    columns = (
        "(source_file, row_no, material_name, model_code, "
        "series_label, breaking_label, frame_current_label, poles_label, "
        "current_label, voltage_label, curve_label, rcd_poles_label, "
        "gold_slots_json, brand_hint)"
    )

    BATCH = 50
    for batch_start in range(0, len(data), BATCH):
        chunk = data[batch_start : batch_start + BATCH]
        values: list[str] = []
        for offset, r in enumerate(chunk):
            row_no = batch_start + offset + 1
            material = (r[COL_NAME] or "").strip()
            model = (r[COL_MODEL] or "").strip()
            series = (r[COL_SERIES] or "").strip()
            if not series:
                m = PAREN_RE.search(material)
                if m:
                    series = m.group(1).strip()
            breaking = (r[COL_BREAK] or "").strip()
            frame = (r[COL_FRAME] or "").strip()
            poles = (r[COL_POLE] or "").strip()
            current = (r[COL_CURRENT] or "").strip()
            voltage = (r[COL_VOLTAGE] or "").strip()
            curve = (r[COL_CURVE] or "").strip()
            rcd = (r[COL_RCD] or "").strip()

            gold_slots = {}
            if series:
                gold_slots["series"] = series
            if breaking:
                gold_slots["breaking"] = breaking
            if frame:
                gold_slots["frame_current"] = frame
            if poles:
                gold_slots["pole"] = poles
            if current:
                gold_slots["current"] = current
            if voltage:
                gold_slots["voltage"] = voltage
            if curve:
                gold_slots["trip_curve"] = curve
            if rcd:
                gold_slots["rcd_pole"] = rcd

            gold_slots_str = json.dumps(gold_slots, ensure_ascii=False)
            brand = infer_brand(series, model)

            values.append(
                f"({sql_str(src_basename)}, {row_no}, "
                f"{sql_str(material)}, {sql_str(model)}, "
                f"{sql_str(series)}, {sql_str(breaking)}, {sql_str(frame)}, {sql_str(poles)}, "
                f"{sql_str(current)}, {sql_str(voltage)}, {sql_str(curve)}, {sql_str(rcd)}, "
                f"{sql_str(gold_slots_str)}, {sql_str(brand)})"
            )

        lines.append(f"INSERT INTO gold_dataset {columns} VALUES")
        lines.append(",\n".join(values) + ";")
        lines.append("")

    # 末尾打印 brand 推断分布，便于 review
    lines.append("-- ============================================================================")
    lines.append("-- 内部统计（生成时刻）")
    from collections import Counter
    brand_counter: Counter = Counter()
    for r in data:
        s = (r[COL_SERIES] or "").strip() or PAREN_RE.search((r[COL_NAME] or "")).group(1) if PAREN_RE.search(r[COL_NAME] or "") else (r[COL_SERIES] or "").strip()
        brand_counter[infer_brand(s, r[COL_MODEL] or "") or "(unknown)"] += 1
    for brand, cnt in brand_counter.most_common():
        lines.append(f"--   brand={brand:<14} count={cnt}")
    lines.append("-- ============================================================================")

    with open(out, "w", encoding="utf-8") as f:
        f.write("\n".join(lines))

    print(f"[OK] 写入 {out}")
    print(f"     总行数：{len(data)}")
    print("     brand 推断分布：")
    for brand, cnt in brand_counter.most_common():
        print(f"       {brand:<14} {cnt}")


if __name__ == "__main__":
    main()

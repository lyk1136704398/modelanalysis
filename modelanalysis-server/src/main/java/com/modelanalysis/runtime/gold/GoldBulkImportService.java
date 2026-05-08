package com.modelanalysis.runtime.gold;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.alibaba.excel.metadata.data.ReadCellData;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modelanalysis.domain.entity.GoldDataset;
import com.modelanalysis.mapper.GoldDatasetMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 金标批量导入：基于 EasyExcel 解析 .xlsx，去重落库到 {@code gold_dataset}。
 *
 * <p><b>Excel 格式约定</b>：</p>
 * <ul>
 *   <li>第一行为列头（中文/英文均可，自动归一化为 snake_case）</li>
 *   <li>必填列 {@code model_code}（也接受 {@code 型号} / {@code modelCode}）</li>
 *   <li>可选列：{@code material_name, brand_hint, series_label, breaking_label,
 *       frame_current_label, poles_label, current_label, voltage_label, curve_label,
 *       rcd_poles_label, gold_slots_json, source_file}</li>
 *   <li>如果 {@code gold_slots_json} 单元格含合法 JSON 且其中带 {@code series}/{@code brand}，
 *       而对应外层列为空，则自动反填 {@code series_label}/{@code brand_hint}</li>
 * </ul>
 *
 * <p><b>去重策略</b>：以 {@code model_code} 在表中已存在视为重复（skipped），不更新原行。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoldBulkImportService {

    private final GoldDatasetMapper mapper;
    private final ObjectMapper json = new ObjectMapper();

    /**
     * 中文列头 → 标准 snake_case 列名 的映射（仅在 Excel header 是中文时生效）。
     */
    private static final Map<String, String> CN_HEADER_ALIASES = Map.ofEntries(
            Map.entry("型号", "model_code"),
            Map.entry("型号规格", "model_code"),
            Map.entry("规格型号", "model_code"),
            Map.entry("产品型号", "model_code"),
            Map.entry("物料名称", "material_name"),
            Map.entry("物料", "material_name"),
            Map.entry("分类名称", "material_name"),
            Map.entry("品牌", "brand_hint"),
            Map.entry("品牌推断", "brand_hint"),
            Map.entry("系列", "series_label"),
            Map.entry("分断能力", "breaking_label"),
            Map.entry("额定短路分断能力", "breaking_label"),
            Map.entry("额定极限短路分断能力", "breaking_label"),
            Map.entry("极限短路分断能力", "breaking_label"),
            Map.entry("壳架电流", "frame_current_label"),
            Map.entry("极数", "poles_label"),
            Map.entry("漏电极数", "rcd_poles_label"),
            Map.entry("额定电流", "current_label"),
            Map.entry("电压", "voltage_label"),
            Map.entry("额定电压等级", "voltage_label"),
            Map.entry("脱扣曲线", "curve_label"),
            Map.entry("瞬时脱扣特性曲线", "curve_label"),
            Map.entry("金标JSON", "gold_slots_json"),
            Map.entry("金标_json", "gold_slots_json"),
            Map.entry("来源文件", "source_file")
    );

    /**
     * 中文 slot 列头 → 英文 slot key 的映射。
     * 覆盖常见设备类型的参数列名，保证 gold_slots_json 里的 key 是 ASCII，
     * 从而让 TemplateInductor 生成合法的 Java 命名捕获组。
     */
    private static final Map<String, String> SLOT_KEY_ALIASES = Map.ofEntries(
            // ===== 电流互感器 / 电压互感器 =====
            Map.entry("一次电流", "primary_current"),
            Map.entry("一次额定电流", "primary_current"),
            Map.entry("二次电流", "secondary_current"),
            Map.entry("二次额定电流", "secondary_current"),
            Map.entry("一次电压", "primary_voltage"),
            Map.entry("二次电压", "secondary_voltage"),
            Map.entry("精度等级", "accuracy"),
            Map.entry("准确级", "accuracy"),
            Map.entry("准确级次", "accuracy"),
            Map.entry("精度", "accuracy"),
            Map.entry("变比", "ratio"),
            Map.entry("额定变比", "ratio"),
            Map.entry("容量", "burden"),
            Map.entry("额定容量", "burden"),
            Map.entry("负荷", "burden"),
            // ===== 接触器 / 继电器 =====
            Map.entry("线圈电压", "coil_voltage"),
            Map.entry("控制电压", "coil_voltage"),
            Map.entry("额定控制电源电压", "coil_voltage"),
            Map.entry("吸合电压", "pickup_voltage"),
            Map.entry("辅助触点", "aux_contact"),
            Map.entry("主触点电流", "main_current"),
            // ===== 通用 =====
            Map.entry("额定功率", "rated_power"),
            Map.entry("额定频率", "frequency"),
            Map.entry("频率", "frequency"),
            Map.entry("额定绝缘电压", "insulation_voltage"),
            Map.entry("绝缘电压", "insulation_voltage"),
            Map.entry("防护等级", "protection_class"),
            Map.entry("外壳防护等级", "protection_class"),
            Map.entry("安装方式", "mounting_type"),
            Map.entry("工作温度", "operating_temp"),
            Map.entry("额定工作电压", "rated_voltage"),
            Map.entry("额定工作电流", "rated_current")
    );

    /**
     * 已映射到 GoldDataset 固定字段的 snake_case key 集合——其余 key 会归入 extra_slots。
     */
    private static final Set<String> KNOWN_KEYS = Set.of(
            "model_code", "material_name", "brand_hint", "series_label",
            "breaking_label", "frame_current_label", "poles_label", "rcd_poles_label",
            "current_label", "voltage_label", "curve_label",
            "gold_slots_json", "source_file"
    );

    /**
     * Excel 上传入口。
     *
     * @param in                Excel 文件流（.xlsx）
     * @param defaultSourceFile 当 Excel 内未提供 {@code source_file} 列时使用的来源标记
     */
    public ImportReport importExcel(InputStream in, String defaultSourceFile) {
        long t0 = System.currentTimeMillis();
        ImportReport report = new ImportReport();
        ExcelRowListener listener = new ExcelRowListener();
        try {
            EasyExcel.read(in, listener).sheet().doRead();
        } catch (Exception ex) {
            log.warn("[GoldBulkImport] easyexcel read failed: {}", ex.getMessage(), ex);
            report.errors.add(new RowError(0, "Excel 解析失败: " + ex.getMessage()));
            report.costMs = System.currentTimeMillis() - t0;
            return report;
        }
        List<Map<String, String>> rows = listener.rows;
        report.total = rows.size();
        if (rows.isEmpty()) {
            report.errors.add(new RowError(0, "Excel 中没有数据行（或 header 不识别）"));
            report.costMs = System.currentTimeMillis() - t0;
            return report;
        }
        importRows(rows, defaultSourceFile, report);
        report.costMs = System.currentTimeMillis() - t0;
        return report;
    }

    @Transactional
    protected void importRows(List<Map<String, String>> rows, String defaultSourceFile, ImportReport report) {
        if (rows.isEmpty()) return;

        // 1) 收集所有 model_code，预查 db 中已存在
        Set<String> incomingCodes = rows.stream()
                .map(r -> r.getOrDefault("model_code", "").trim())
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toCollection(HashSet::new));
        Set<String> existed = new HashSet<>();
        if (!incomingCodes.isEmpty()) {
            // 拆批查询，避免 IN 子句过长
            List<String> codes = new ArrayList<>(incomingCodes);
            int batch = 500;
            for (int i = 0; i < codes.size(); i += batch) {
                List<String> sub = codes.subList(i, Math.min(i + batch, codes.size()));
                LambdaQueryWrapper<GoldDataset> q = new LambdaQueryWrapper<>();
                q.in(GoldDataset::getModelCode, sub).select(GoldDataset::getModelCode);
                for (GoldDataset g : mapper.selectList(q)) {
                    existed.add(g.getModelCode());
                }
            }
        }

        // 2) 一行一行 insert
        Set<String> seenInBatch = new HashSet<>();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, String> r = rows.get(i);
            int rowNo = i + 1;
            String modelCode = r.getOrDefault("model_code", "").trim();
            if (modelCode.isEmpty()) {
                report.failed++;
                report.errors.add(new RowError(rowNo, "model_code 为空"));
                continue;
            }
            if (existed.contains(modelCode) || !seenInBatch.add(modelCode)) {
                report.skipped++;
                continue;
            }

            // gold_slots_json 校验 + 字段反推
            String slotsJson = r.getOrDefault("gold_slots_json", "").trim();
            Map<String, Object> slots = new LinkedHashMap<>();
            if (!slotsJson.isEmpty()) {
                try {
                    slots = json.readValue(slotsJson, new TypeReference<Map<String, Object>>() {});
                } catch (Exception ex) {
                    report.failed++;
                    report.errors.add(new RowError(rowNo, "gold_slots_json 不是合法 JSON: " + ex.getMessage()));
                    continue;
                }
            }

            GoldDataset row = new GoldDataset();
            row.setModelCode(modelCode);
            row.setMaterialName(blankToNull(r.get("material_name")));
            row.setSourceFile(coalesce(blankToNull(r.get("source_file")), defaultSourceFile));
            row.setRowNo(rowNo);

            // brand / series 反推（外列为空时从 gold_slots_json 取）
            String brandHint = blankToNull(r.get("brand_hint"));
            if (brandHint == null && slots.get("brand") != null) brandHint = String.valueOf(slots.get("brand"));
            row.setBrandHint(brandHint);

            String seriesLabel = blankToNull(r.get("series_label"));
            if (seriesLabel == null && slots.get("series") != null) seriesLabel = String.valueOf(slots.get("series"));
            // series 为空时用 material_name 兜底（如"电流互感器"/"交流接触器"），保证聚类有分组依据
            if (seriesLabel == null) seriesLabel = blankToNull(r.get("material_name"));
            row.setSeriesLabel(seriesLabel);

            String breakingLabel = blankToNull(r.get("breaking_label"));
            String frameCurrentLabel = blankToNull(r.get("frame_current_label"));
            String polesLabel = blankToNull(r.get("poles_label"));
            String currentLabel = blankToNull(r.get("current_label"));
            String voltageLabel = blankToNull(r.get("voltage_label"));
            String curveLabel = blankToNull(r.get("curve_label"));
            String rcdPolesLabel = blankToNull(r.get("rcd_poles_label"));
            row.setBreakingLabel(breakingLabel);
            row.setFrameCurrentLabel(frameCurrentLabel);
            row.setPolesLabel(polesLabel);
            row.setCurrentLabel(currentLabel);
            row.setVoltageLabel(voltageLabel);
            row.setCurveLabel(curveLabel);
            row.setRcdPolesLabel(rcdPolesLabel);

            // gold_slots_json 构建：已有 JSON + 已知固定字段 + 本行多余列（设备独有参数）
            if (seriesLabel != null) slots.putIfAbsent("series", seriesLabel);
            if (brandHint != null) slots.putIfAbsent("brand", brandHint);
            if (breakingLabel != null) slots.putIfAbsent("breaking", breakingLabel);
            if (frameCurrentLabel != null) slots.putIfAbsent("frame_current", frameCurrentLabel);
            if (polesLabel != null) slots.putIfAbsent("poles", polesLabel);
            if (currentLabel != null) slots.putIfAbsent("current", currentLabel);
            if (voltageLabel != null) slots.putIfAbsent("voltage", voltageLabel);
            if (curveLabel != null) slots.putIfAbsent("curve", curveLabel);
            if (rcdPolesLabel != null) slots.putIfAbsent("rcd_poles", rcdPolesLabel);

            // 将本行所有未归入固定字段的列（设备独有参数如线圈电压/一次电流等）追加到 slots
            for (Map.Entry<String, String> e : r.entrySet()) {
                if (KNOWN_KEYS.contains(e.getKey())) continue;
                String v = blankToNull(e.getValue());
                if (v != null) slots.putIfAbsent(e.getKey(), v);
            }
            try {
                row.setGoldSlotsJson(slots.isEmpty() ? null : json.writeValueAsString(slots));
            } catch (Exception ex) {
                report.failed++;
                report.errors.add(new RowError(rowNo, "gold_slots_json 序列化失败: " + ex.getMessage()));
                continue;
            }

            row.setParseStatus("pending");
            row.setCreatedAt(LocalDateTime.now());

            try {
                mapper.insert(row);
                report.imported++;
                report.importedIds.add(row.getId());
            } catch (Exception ex) {
                report.failed++;
                report.errors.add(new RowError(rowNo, "db insert 失败: " + ex.getMessage()));
            }
        }
    }

    // -------------------------------------------------------------- helpers

    /**
     * EasyExcel 行监听器：在 {@link #invokeHeadMap} 中读取列头建立 col-index → key 映射，
     * 在 {@link #invoke} 中按 header 把每行 cell 投射成 {@code Map<String,String>}。
     */
    static class ExcelRowListener extends AnalysisEventListener<Map<Integer, Object>> {

        /** 第 N 列 → 归一化后的列名 */
        final Map<Integer, String> headerByCol = new HashMap<>();
        final List<Map<String, String>> rows = new ArrayList<>();

        @Override
        public void invokeHeadMap(Map<Integer, String> headMap, AnalysisContext context) {
            for (Map.Entry<Integer, String> e : headMap.entrySet()) {
                String raw = e.getValue();
                if (raw == null) continue;
                String trimmed = raw.trim();
                if (trimmed.isEmpty()) continue;
                // 中文别名优先匹配；其次再按 camel/space → snake_case 归一
                String key = CN_HEADER_ALIASES.get(trimmed);
                if (key == null) key = SLOT_KEY_ALIASES.getOrDefault(trimmed, normalizeKey(trimmed));
                headerByCol.put(e.getKey(), key);
            }
        }

        @Override
        public void invoke(Map<Integer, Object> data, AnalysisContext context) {
            if (data == null || data.isEmpty()) return;
            Map<String, String> r = new LinkedHashMap<>();
            for (Map.Entry<Integer, Object> e : data.entrySet()) {
                String key = headerByCol.get(e.getKey());
                if (key == null || key.isBlank()) continue;
                String v = stringifyCell(e.getValue());
                if (v != null) r.put(key, v);
            }
            // 整行空白行跳过
            if (r.values().stream().allMatch(s -> s == null || s.isBlank())) return;
            rows.add(r);
        }

        @Override
        public void doAfterAllAnalysed(AnalysisContext context) {
            // no-op
        }
    }

    /** 把 EasyExcel 单元格值转为字符串：兼容 ReadCellData / Number / String / Boolean。 */
    static String stringifyCell(Object cell) {
        if (cell == null) return null;
        if (cell instanceof ReadCellData<?> rcd) {
            // ReadCellData 在 Map<Integer,Object> 模式下一般已被 EasyExcel 解开成 String，
            // 但保险起见再处理一遍。
            if (rcd.getStringValue() != null) return rcd.getStringValue();
            if (rcd.getNumberValue() != null) return rcd.getNumberValue().toPlainString();
            if (rcd.getBooleanValue() != null) return String.valueOf(rcd.getBooleanValue());
            return null;
        }
        return cell.toString();
    }

    /** 列名归一化：camelCase → snake_case，去掉空格，全小写。 */
    static String normalizeKey(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        // camelCase → snake_case
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isUpperCase(c) && i > 0 && Character.isLowerCase(s.charAt(i - 1))) {
                sb.append('_');
            }
            sb.append(Character.toLowerCase(c));
        }
        return sb.toString().replace(' ', '_').replace('-', '_');
    }

    private static String blankToNull(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private static String coalesce(String a, String b) {
        return a != null ? a : b;
    }

    // -------------------------------------------------------------- DTO

    /** 上传报告：成功 / 跳过(重复) / 失败(校验错) + 错误明细。 */
    public static class ImportReport {
        public int total;
        public int imported;
        public int skipped;
        public int failed;
        public long costMs;
        public List<RowError> errors = new ArrayList<>();
        public List<Long> importedIds = new ArrayList<>();
    }

    public static class RowError {
        public int row;
        public String msg;

        public RowError() {}
        public RowError(int row, String msg) {
            this.row = row;
            this.msg = msg;
        }
    }
}

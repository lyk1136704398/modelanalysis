package com.modelanalysis.runtime.gold;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modelanalysis.common.api.ErrorCode;
import com.modelanalysis.common.exception.BizException;
import com.modelanalysis.domain.dto.parse.ParseRequest;
import com.modelanalysis.domain.dto.parse.ParseResponse;
import com.modelanalysis.domain.dto.parse.Segment;
import com.modelanalysis.domain.entity.GoldDataset;
import com.modelanalysis.mapper.GoldDatasetMapper;
import com.modelanalysis.runtime.l0.ParseService;
import com.modelanalysis.runtime.l1.NormalizeContext;
import com.modelanalysis.runtime.l1.NormalizePipeline;
import com.modelanalysis.runtime.l1.NormalizeResult;
import com.modelanalysis.runtime.l2.TemplateRegistry;
import com.modelanalysis.runtime.l3.TemplateStruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.regex.Pattern;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 金标解析对账服务：
 * <ul>
 *     <li>把金标 model_code 喂给 ParseService 跑一遍</li>
 *     <li>把解析结果与金标 slot 做字段级 diff</li>
 *     <li>写回 parse_status / parse_result_json / parse_diff_json</li>
 * </ul>
 *
 * <p>parse_status 取值：
 * <pre>
 *   parsed    全部金标字段命中且值一致
 *   partial   解析器返回 partial（必填 slot 缺）
 *   mismatch  解析成功但与金标存在字段值不一致
 *   failed    解析器抛 BizException（无模板 / 正则不命中）
 *   pending   尚未跑过解析
 * </pre>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GoldDatasetService {

    private final GoldDatasetMapper mapper;
    private final ParseService parseService;
    private final NormalizePipeline normalizePipeline;
    private final TemplateRegistry templateRegistry;
    private final ObjectMapper json = new ObjectMapper();

    /**
     * 金标 slot 字段 → 解析输出 segment 名 的映射规则。
     * 解析端通常用 slot 业务名（series / breaking / pole / current 等），
     * 而金标 JSON 里也用同名 key —— 这里保留扩展点，便于将来对账多名
     */
    private static final Map<String, String> SLOT_ALIAS = new HashMap<>();

    static {
        // gold key -> segment name
        SLOT_ALIAS.put("series", "series");
        SLOT_ALIAS.put("breaking", "breaking");
        SLOT_ALIAS.put("frame_current", "frame_current");
        SLOT_ALIAS.put("pole", "pole");
        SLOT_ALIAS.put("current", "current");
        SLOT_ALIAS.put("voltage", "voltage");
        SLOT_ALIAS.put("trip_curve", "trip_curve");
        SLOT_ALIAS.put("rcd_pole", "rcd_pole");
    }

    /**
     * 这些金标字段在 1000 条数据中 100% 缺失（见 docs/gold-1000-analysis.md），
     * 解析端可以输出，但「金标缺失」时不参与对账（既不算对也不算错）。
     */
    private static final List<String> NON_SCORING_GOLD_FIELDS =
            List.of("voltage", "trip_curve", "rcd_pole");

    // ============================ 单条解析 ============================

    public ParseOutcome parseOne(Long id, String clientIp) {
        GoldDataset row = mapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "gold row not found: " + id);
        }
        return parseAndPersist(row, clientIp);
    }

    // ============================ 批量解析 ============================

    /**
     * 批量跑解析。可以按 status 过滤（pending/failed/mismatch/null=全部）。
     *
     * @param statusFilter 状态过滤，null/empty 表示所有
     * @param limit        本次最多处理多少条（避免一次性卡死，建议 200~500）
     * @return 处理结果汇总
     */
    public BatchSummary runBatch(String statusFilter, int limit, String clientIp) {
        if (limit <= 0) limit = 200;

        // 防呆：没有 active 模板，跑了也是浪费 —— 直接报错，让用户先去激活
        int activeCount = templateRegistry.all().size();
        if (activeCount == 0) {
            throw new BizException(ErrorCode.PARAM_INVALID,
                    "当前没有 active 状态的模板，跑批必然全部 failed。请先到「模板管理」把至少一个模板的状态切换为 active 再来跑批。");
        }

        LambdaQueryWrapper<GoldDataset> qw = new LambdaQueryWrapper<>();
        if (statusFilter != null && !statusFilter.isBlank()) {
            qw.eq(GoldDataset::getParseStatus, statusFilter);
        }
        qw.orderByAsc(GoldDataset::getId).last("LIMIT " + limit);

        List<GoldDataset> rows = mapper.selectList(qw);
        BatchSummary sum = new BatchSummary();
        sum.total = rows.size();

        long t0 = System.currentTimeMillis();
        for (GoldDataset row : rows) {
            try {
                ParseOutcome outcome = parseAndPersist(row, clientIp);
                switch (outcome.status()) {
                    case "parsed"   -> sum.parsed++;
                    case "partial"  -> sum.partial++;
                    case "mismatch" -> sum.mismatch++;
                    case "failed"   -> sum.failed++;
                    default         -> { /* */ }
                }
            } catch (Exception ex) {
                sum.failed++;
                log.warn("[GoldBatch] row {} unexpected error: {}", row.getId(), ex.getMessage());
            }
        }
        sum.costMs = (int) (System.currentTimeMillis() - t0);
        return sum;
    }

    // ============================ 模板命中诊断 ============================

    /**
     * 列出全部 active 模板对该 gold 行的命中情况，用于排查为什么某模板没匹配上。
     */
    public Map<String, Object> diagnose(Long id) {
        GoldDataset row = mapper.selectById(id);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "gold row not found: " + id);
        }

        // 走 L1 归一
        NormalizeResult norm = normalizePipeline.run(NormalizeContext.builder()
                .raw(row.getModelCode())
                .hintBrand(row.getBrandHint())
                .hintSeries(row.getSeriesLabel())
                .trace(false)
                .build());
        String compact = norm.getNormalized() == null ? "" : norm.getNormalized().replaceAll("\\s+", "");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", row.getId());
        out.put("modelCode", row.getModelCode());
        out.put("hintBrand", row.getBrandHint());
        out.put("hintSeries", row.getSeriesLabel());
        out.put("normalized", norm.getNormalized());
        out.put("compact", compact);

        // 检查每个 active 模板
        List<Map<String, Object>> templates = new ArrayList<>();
        var allActive = templateRegistry.all();
        out.put("activeTemplateCount", allActive.size());

        for (var t : allActive) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("templateCode", t.getTemplateCode());
            r.put("brandCode", t.getBrandCode());
            r.put("seriesCode", t.getSeriesCode());

            // hint brand 检查
            boolean brandPass = row.getBrandHint() == null
                    || row.getBrandHint().isBlank()
                    || row.getBrandHint().equalsIgnoreCase(t.getBrandCode());
            r.put("brandHintPass", brandPass);

            // hint series 检查
            boolean seriesPass = row.getSeriesLabel() == null
                    || row.getSeriesLabel().isBlank()
                    || row.getSeriesLabel().equalsIgnoreCase(t.getSeriesCode());
            r.put("seriesHintPass", seriesPass);

            // regex 检查
            String regex = null;
            String regexCompileError = null;
            Boolean regexMatch = null;
            try {
                TemplateStruct s = json.readValue(t.getTemplateStruct(), TemplateStruct.class);
                regex = s.getRegex();
                if (regex == null || regex.isBlank()) {
                    regexCompileError = "templateStruct.regex is empty";
                } else {
                    try {
                        Pattern p = Pattern.compile(regex);
                        regexMatch = p.matcher(compact).matches();
                    } catch (Exception ex) {
                        regexCompileError = "regex compile failed: " + ex.getMessage();
                    }
                }
            } catch (Exception ex) {
                regexCompileError = "templateStruct invalid JSON: " + ex.getMessage();
            }
            r.put("regex", regex);
            r.put("regexMatch", regexMatch);
            if (regexCompileError != null) r.put("regexError", regexCompileError);

            // 总判定
            String verdict;
            if (!brandPass) verdict = "skipped_by_brand_hint";
            else if (!seriesPass) verdict = "skipped_by_series_hint";
            else if (regexCompileError != null) verdict = "regex_error";
            else if (Boolean.TRUE.equals(regexMatch)) verdict = "MATCH";
            else verdict = "regex_no_match";
            r.put("verdict", verdict);

            templates.add(r);
        }
        out.put("templates", templates);

        // 提示
        if (allActive.isEmpty()) {
            out.put("hint", "没有 active 模板。请到「模板管理」把 SJ200 模板的 status 切换为 active。");
        } else {
            long matchCount = templates.stream().filter(r -> "MATCH".equals(r.get("verdict"))).count();
            if (matchCount == 0) {
                out.put("hint", "无任何 active 模板命中。请按 verdict 字段定位失败原因（brand / series / regex 三选一）。");
            } else {
                out.put("hint", "有 " + matchCount + " 个模板命中，看 verdict=MATCH 的那行。");
            }
        }
        return out;
    }

    // ============================ 内部：解析 + diff + 落库 ============================

    @SuppressWarnings("unchecked")
    private ParseOutcome parseAndPersist(GoldDataset row, String clientIp) {
        ParseRequest req = new ParseRequest();
        req.setRaw(row.getModelCode());
        req.setHintBrand(row.getBrandHint());
        req.setHintSeries(row.getSeriesLabel());
        req.setTrace(false);

        String status;
        ParseResponse resp = null;
        String error = null;

        try {
            resp = parseService.parse(req, clientIp);
        } catch (BizException biz) {
            error = biz.getMessage();
            status = "failed";
        } catch (Exception ex) {
            error = ex.getClass().getSimpleName() + ": " + ex.getMessage();
            status = "failed";
        }

        Map<String, Object> diff;
        if (resp == null) {
            diff = Map.of("kind", "failed", "reason", error == null ? "unknown" : error);
            status = "failed";
        } else if (resp.getMissingSlots() != null && !resp.getMissingSlots().isEmpty()) {
            diff = Map.of(
                    "kind", "partial",
                    "missing", resp.getMissingSlots()
            );
            status = "partial";
        } else {
            // 解析成功 —— 与金标做 diff
            Map<String, String> goldSlots = parseGoldSlots(row.getGoldSlotsJson());
            DiffResult dr = diffSlots(goldSlots, resp.getSegments());
            diff = new LinkedHashMap<>();
            diff.put("kind", dr.allMatch ? "match" : "mismatch");
            diff.put("matched", dr.matched);
            diff.put("mismatched", dr.mismatched);
            diff.put("missingFromParse", dr.missingFromParse);
            diff.put("extraFromParse", dr.extraFromParse);
            status = dr.allMatch ? "parsed" : "mismatch";
        }

        // 写回
        row.setParseStatus(status);
        row.setParseAt(LocalDateTime.now());
        if (resp != null) {
            row.setParseTemplateCode(resp.getTemplateCode());
            try {
                row.setParseResultJson(json.writeValueAsString(resp));
            } catch (Exception ignore) {
                /* */
            }
        } else {
            row.setParseTemplateCode(null);
            row.setParseResultJson(null);
        }
        row.setParseError(error);
        try {
            row.setParseDiffJson(json.writeValueAsString(diff));
        } catch (Exception ignore) {
            /* */
        }
        mapper.updateById(row);

        return new ParseOutcome(row.getId(), status, error, resp, diff);
    }

    @SuppressWarnings("unchecked")
    private Map<String, String> parseGoldSlots(String goldJson) {
        if (goldJson == null || goldJson.isBlank()) return Map.of();
        try {
            return json.readValue(goldJson, new TypeReference<Map<String, String>>() {
            });
        } catch (Exception e) {
            log.warn("[Gold] bad gold_slots_json: {}", e.getMessage());
            return Map.of();
        }
    }

    /**
     * 字段级 diff：
     * 1) 金标里有的字段 → 解析输出里必须有，且值经过规约后相等
     * 2) 金标里没有的字段 → 解析输出可以有也可以没有，不参与对账（除非进入 NON_SCORING）
     * 3) 三个 100% 缺失的金标字段（voltage/trip_curve/rcd_pole）：跳过对账
     */
    private DiffResult diffSlots(Map<String, String> goldSlots, List<Segment> segments) {
        DiffResult r = new DiffResult();
        Map<String, Segment> bySegName = new HashMap<>();
        if (segments != null) {
            for (Segment s : segments) {
                if (s.getName() != null) {
                    bySegName.put(s.getName(), s);
                }
            }
        }

        for (Map.Entry<String, String> e : goldSlots.entrySet()) {
            String key = e.getKey();
            String goldVal = e.getValue();
            if (goldVal == null || goldVal.isBlank()) continue;

            String segName = SLOT_ALIAS.getOrDefault(key, key);
            Segment seg = bySegName.get(segName);

            Map<String, Object> rec = new LinkedHashMap<>();
            rec.put("slot", key);
            rec.put("gold", goldVal);
            rec.put("parsed", seg == null ? null : seg.getValue());

            if (seg == null || seg.getValue() == null) {
                r.missingFromParse.add(rec);
                r.allMatch = false;
                continue;
            }
            if (loosenEq(goldVal, seg.getValue(), seg.getNumericValue())) {
                r.matched.add(rec);
            } else {
                r.mismatched.add(rec);
                r.allMatch = false;
            }
        }

        // 解析端有但金标里没有 ─ 仅记录，不算 mismatch
        Map<String, Boolean> goldHas = new HashMap<>();
        for (String k : goldSlots.keySet()) goldHas.put(SLOT_ALIAS.getOrDefault(k, k), true);
        if (segments != null) {
            for (Segment s : segments) {
                if (s.getName() == null) continue;
                if (Boolean.TRUE.equals(goldHas.get(s.getName()))) continue;
                if (NON_SCORING_GOLD_FIELDS.contains(s.getName())) continue;
                Map<String, Object> rec = new LinkedHashMap<>();
                rec.put("slot", s.getName());
                rec.put("parsed", s.getValue());
                r.extraFromParse.add(rec);
            }
        }
        return r;
    }

    /**
     * 宽松值相等：
     * 1) 同串相等
     * 2) 数值相等（金标 "16" vs 解析 "16A"，比较 numericValue）
     * 3) 大小写无关
     * 4) 去掉常见单位后缀比较
     */
    private boolean loosenEq(String goldVal, String parsedVal, BigDecimal numeric) {
        if (goldVal == null || parsedVal == null) return false;
        String g = goldVal.trim().toLowerCase(Locale.ROOT);
        String p = parsedVal.trim().toLowerCase(Locale.ROOT);
        if (g.equals(p)) return true;

        // 数值比较：金标 "16" vs 解析 numeric=16
        try {
            BigDecimal gNum = new BigDecimal(stripUnit(g));
            if (numeric != null && gNum.compareTo(numeric) == 0) return true;
            BigDecimal pNum = new BigDecimal(stripUnit(p));
            if (gNum.compareTo(pNum) == 0) return true;
        } catch (NumberFormatException ignore) {
            /* fall-through */
        }

        // 去单位再比
        if (stripUnit(g).equals(stripUnit(p))) return true;
        return false;
    }

    private String stripUnit(String s) {
        return s.replaceAll("[a-zA-Z+\\s]+$", "").trim();
    }

    // ============================ DTO ============================

    public record ParseOutcome(Long id, String status, String error,
                               ParseResponse response, Map<String, Object> diff) {
    }

    public static class BatchSummary {
        public int total;
        public int parsed;
        public int partial;
        public int mismatch;
        public int failed;
        public int costMs;
    }

    private static class DiffResult {
        boolean allMatch = true;
        final List<Map<String, Object>> matched = new ArrayList<>();
        final List<Map<String, Object>> mismatched = new ArrayList<>();
        final List<Map<String, Object>> missingFromParse = new ArrayList<>();
        final List<Map<String, Object>> extraFromParse = new ArrayList<>();
    }
}

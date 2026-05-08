package com.modelanalysis.controller.admin;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modelanalysis.common.api.ErrorCode;
import com.modelanalysis.common.api.PageQuery;
import com.modelanalysis.common.api.PageResult;
import com.modelanalysis.common.api.Result;
import com.modelanalysis.common.exception.BizException;
import com.modelanalysis.common.util.JsonFieldSanitizer;
import com.modelanalysis.domain.dto.admin.RegexTestRequest;
import com.modelanalysis.domain.dto.admin.RegexTestResponse;
import com.fasterxml.jackson.core.type.TypeReference;
import com.modelanalysis.domain.entity.ClusterRecord;
import com.modelanalysis.domain.entity.GoldDataset;
import com.modelanalysis.domain.entity.ModelTemplate;
import com.modelanalysis.mapper.ClusterRecordMapper;
import com.modelanalysis.mapper.GoldDatasetMapper;
import com.modelanalysis.mapper.ModelTemplateMapper;
import com.modelanalysis.runtime.l1.NormalizeContext;
import com.modelanalysis.runtime.l1.NormalizePipeline;
import com.modelanalysis.runtime.l1.NormalizeResult;
import com.modelanalysis.runtime.l2.KeywordRecall;
import com.modelanalysis.runtime.l2.TemplateRegistry;
import com.modelanalysis.runtime.l3.TemplateStruct;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@RestController
@RequestMapping("/api/admin/template")
@RequiredArgsConstructor
public class AdminTemplateController {

    private final ModelTemplateMapper mapper;
    private final TemplateRegistry templateRegistry;
    private final KeywordRecall keywordRecall;
    private final ClusterRecordMapper clusterRecordMapper;
    private final GoldDatasetMapper goldDatasetMapper;
    private final NormalizePipeline normalizePipeline;
    private final ObjectMapper json = new ObjectMapper();

    @GetMapping("/page")
    public Result<PageResult<ModelTemplate>> page(PageQuery q,
                                                  @RequestParam(required = false) String brandCode,
                                                  @RequestParam(required = false) String seriesCode,
                                                  @RequestParam(required = false) String status,
                                                  @RequestParam(required = false) String source) {
        LambdaQueryWrapper<ModelTemplate> w = new LambdaQueryWrapper<>();
        w.eq(ModelTemplate::getDeleted, 0);
        if (brandCode != null && !brandCode.isBlank()) w.eq(ModelTemplate::getBrandCode, brandCode);
        if (seriesCode != null && !seriesCode.isBlank()) w.eq(ModelTemplate::getSeriesCode, seriesCode);
        if (status != null && !status.isBlank()) w.eq(ModelTemplate::getStatus, status);
        if (source != null && !source.isBlank()) w.eq(ModelTemplate::getSource, source);
        if (q.getKeyword() != null && !q.getKeyword().isBlank()) {
            String k = q.getKeyword().trim();
            w.and(c -> c.like(ModelTemplate::getTemplateCode, k)
                    .or().like(ModelTemplate::getTemplateSignature, k)
                    .or().like(ModelTemplate::getRemark, k));
        }
        w.orderByDesc(ModelTemplate::getUpdatedAt);
        Page<ModelTemplate> p = new Page<>(q.safePage(), q.safeSize());
        return Result.ok(PageResult.of(mapper.selectPage(p, w)));
    }

    @GetMapping("/{id}")
    public Result<ModelTemplate> get(@PathVariable Long id) {
        return Result.ok(mapper.selectById(id));
    }

    /**
     * 统计接口：按筛选条件汇总模板数 + 总样本覆盖量。
     *
     * <p>用途：「模板管理」页头部 summary 条显示「共 N 个草稿，可覆盖 X 条金标」，
     * 也供金标上传完毕后展示建模收益。</p>
     *
     * <pre>
     * GET /api/admin/template/stats?status=draft&source=msa
     *   → { templateCount: 40, totalSupport: 240, avgConfidence: 0.87, ...byStatus: {...} }
     * </pre>
     */
    @GetMapping("/stats")
    public Result<Map<String, Object>> stats(@RequestParam(required = false) String brandCode,
                                             @RequestParam(required = false) String seriesCode,
                                             @RequestParam(required = false) String status,
                                             @RequestParam(required = false) String source) {
        LambdaQueryWrapper<ModelTemplate> w = new LambdaQueryWrapper<>();
        w.eq(ModelTemplate::getDeleted, 0);
        if (brandCode != null && !brandCode.isBlank()) w.eq(ModelTemplate::getBrandCode, brandCode);
        if (seriesCode != null && !seriesCode.isBlank()) w.eq(ModelTemplate::getSeriesCode, seriesCode);
        if (status != null && !status.isBlank()) w.eq(ModelTemplate::getStatus, status);
        if (source != null && !source.isBlank()) w.eq(ModelTemplate::getSource, source);

        List<ModelTemplate> list = mapper.selectList(w);
        long totalSupport = list.stream()
                .mapToLong(t -> t.getSupport() == null ? 0L : t.getSupport())
                .sum();
        double avgConf = list.stream()
                .filter(t -> t.getConfidence() != null)
                .mapToDouble(t -> t.getConfidence().doubleValue())
                .average().orElse(0.0);

        // 按 status/source 拆分子计数，方便 UI 一次渲染多个卡片
        Map<String, Long> byStatus = new LinkedHashMap<>();
        Map<String, Long> bySource = new LinkedHashMap<>();
        Map<String, Long> supportByStatus = new LinkedHashMap<>();
        for (ModelTemplate t : list) {
            byStatus.merge(t.getStatus() == null ? "unknown" : t.getStatus(), 1L, Long::sum);
            bySource.merge(t.getSource() == null ? "unknown" : t.getSource(), 1L, Long::sum);
            if (t.getSupport() != null) {
                supportByStatus.merge(t.getStatus() == null ? "unknown" : t.getStatus(),
                        t.getSupport().longValue(), Long::sum);
            }
        }

        // 真实金标覆盖：直接从 gold_dataset.parse_status 统计，不依赖 support 字段
        // support 字段是估算值（manual 手填 / msa 簇大小，可能跨 job 重叠），不作为准确覆盖依据
        long totalGold = goldDatasetMapper.selectCount(new LambdaQueryWrapper<GoldDataset>());
        Map<String, Long> goldByStatus = new LinkedHashMap<>();
        for (String st : List.of("parsed", "failed", "mismatch", "pending")) {
            LambdaQueryWrapper<GoldDataset> gq = new LambdaQueryWrapper<GoldDataset>()
                    .eq(GoldDataset::getParseStatus, st);
            goldByStatus.put(st, goldDatasetMapper.selectCount(gq));
        }
        long realParsed = goldByStatus.getOrDefault("parsed", 0L);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("templateCount", list.size());
        out.put("totalSupport", totalSupport);
        out.put("supportNote", "support 为估算值（manual 手填 / msa 来自簇大小，多次 W3 可能重叠），不代表唯一金标覆盖数");
        out.put("avgConfidence", Math.round(avgConf * 1000) / 1000.0);
        out.put("byStatus", byStatus);
        out.put("bySource", bySource);
        out.put("supportByStatus", supportByStatus);
        out.put("totalGold", totalGold);
        out.put("realParsed", realParsed);
        out.put("goldByStatus", goldByStatus);
        return Result.ok(out);
    }

    @PostMapping
    public Result<ModelTemplate> create(@Valid @RequestBody ModelTemplate body) {
        sanitizeJsonFields(body);
        validateStruct(body.getTemplateStruct());
        body.setId(null);
        body.setDeleted(0);
        if (body.getStatus() == null || body.getStatus().isBlank()) body.setStatus("draft");
        if (body.getSource() == null || body.getSource().isBlank()) body.setSource("manual");
        mapper.insert(body);
        afterMutation(body);
        return Result.ok(body);
    }

    @PutMapping("/{id}")
    public Result<ModelTemplate> update(@PathVariable Long id, @Valid @RequestBody ModelTemplate body) {
        sanitizeJsonFields(body);
        validateStruct(body.getTemplateStruct());
        body.setId(id);
        mapper.updateById(body);
        ModelTemplate fresh = mapper.selectById(id);
        afterMutation(fresh);
        return Result.ok(fresh);
    }

    @DeleteMapping("/{id}")
    public Result<Void> delete(@PathVariable Long id) {
        mapper.deleteById(id);
        afterMutation(null);
        return Result.ok();
    }

    /** 状态切换：draft → pending_review → active / archived */
    @PostMapping("/{id}/status")
    public Result<ModelTemplate> changeStatus(@PathVariable Long id, @RequestParam String status) {
        if (!isValidStatus(status)) {
            throw new BizException(ErrorCode.PARAM_INVALID, "status not in {draft, pending_review, active, archived}");
        }
        ModelTemplate b = new ModelTemplate();
        b.setId(id);
        b.setStatus(status);
        mapper.updateById(b);
        ModelTemplate fresh = mapper.selectById(id);
        afterMutation(fresh);
        return Result.ok(fresh);
    }

    /**
     * 模板审核视图：返回该模板对应簇的样本列表 + 用此模板正则的实时模拟解析结果。
     *
     * <p>用于 admin UI「审核 draft 模板」抽屉：</p>
     * <ul>
     *   <li>左侧显示模板基础信息 + 正则</li>
     *   <li>右侧每行样本：raw → normalized → compact → 模板正则匹配 → 抽出的 group 值 → 与金标对比</li>
     * </ul>
     *
     * <p>对手工模板（{@code source != msa}）无簇关联，{@code samples} 字段为空数组。</p>
     */
    @GetMapping("/{id}/samples")
    public Result<Map<String, Object>> samples(@PathVariable Long id) {
        ModelTemplate tpl = mapper.selectById(id);
        if (tpl == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "template not found: " + id);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("template", tpl);

        TemplateStruct struct;
        try {
            struct = json.readValue(tpl.getTemplateStruct(), TemplateStruct.class);
        } catch (Exception ex) {
            out.put("samples", List.of());
            out.put("error", "templateStruct parse error: " + ex.getMessage());
            return Result.ok(out);
        }
        Pattern pattern;
        try {
            pattern = Pattern.compile(struct.getRegex());
        } catch (Exception ex) {
            out.put("samples", List.of());
            out.put("error", "regex compile error: " + ex.getMessage());
            return Result.ok(out);
        }

        // 找簇关联的金标样本 ID 列表
        List<Long> sampleIds = new ArrayList<>();
        if (tpl.getSourceClusterId() != null) {
            ClusterRecord cr = clusterRecordMapper.selectById(tpl.getSourceClusterId());
            if (cr != null) {
                out.put("cluster", cr);
                if (cr.getSampleIds() != null && !cr.getSampleIds().isBlank()) {
                    try {
                        sampleIds = json.readValue(cr.getSampleIds(), new TypeReference<List<Long>>() {});
                    } catch (Exception ignore) { /* */ }
                }
            }
        }

        List<Map<String, Object>> samples = new ArrayList<>();
        if (!sampleIds.isEmpty()) {
            List<GoldDataset> rows = goldDatasetMapper.selectBatchIds(sampleIds);
            for (GoldDataset row : rows) {
                samples.add(buildSampleView(row, struct, pattern));
            }
        }
        out.put("samples", samples);
        out.put("sampleCount", samples.size());
        out.put("matchedCount", samples.stream().filter(s -> Boolean.TRUE.equals(s.get("matched"))).count());
        return Result.ok(out);
    }

    /** 单条样本视图：raw → normalized → compact → 模板正则匹配，并提取所有命名组与金标对比。 */
    private Map<String, Object> buildSampleView(GoldDataset row, TemplateStruct struct, Pattern pattern) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("id", row.getId());
        v.put("modelCode", row.getModelCode());
        v.put("brandHint", row.getBrandHint());
        v.put("seriesLabel", row.getSeriesLabel());
        v.put("parseStatus", row.getParseStatus());
        v.put("parseTemplateCode", row.getParseTemplateCode());

        Map<String, Object> goldSlots = new LinkedHashMap<>();
        if (row.getGoldSlotsJson() != null && !row.getGoldSlotsJson().isBlank()) {
            try {
                goldSlots = json.readValue(row.getGoldSlotsJson(), new TypeReference<Map<String, Object>>() {});
            } catch (Exception ignore) { /* */ }
        }
        v.put("goldSlots", goldSlots);

        // normalize 后再 compact
        String normalized = row.getModelCode() == null ? "" : row.getModelCode();
        try {
            NormalizeResult nr = normalizePipeline.run(NormalizeContext.builder()
                    .raw(row.getModelCode())
                    .hintBrand(row.getBrandHint())
                    .hintSeries(row.getSeriesLabel())
                    .trace(false)
                    .build());
            if (nr.getNormalized() != null) normalized = nr.getNormalized();
        } catch (Exception ignore) { /* */ }
        String compact = normalized.replaceAll("\\s+", "");
        v.put("normalized", normalized);
        v.put("compact", compact);

        Matcher m = pattern.matcher(compact);
        if (!m.matches()) {
            v.put("matched", false);
            return v;
        }
        v.put("matched", true);
        // 抽出所有命名组
        Map<String, Object> groups = new LinkedHashMap<>();
        Matcher nameScan = Pattern.compile("\\(\\?<([A-Za-z][A-Za-z0-9]*)>").matcher(struct.getRegex());
        while (nameScan.find()) {
            String name = nameScan.group(1);
            try {
                groups.put(name, m.group(name));
            } catch (Exception ignore) { /* */ }
        }
        v.put("groups", groups);
        // 字面量 segments：value 字段固定的段位
        Map<String, Object> literals = new LinkedHashMap<>();
        if (struct.getSegments() != null) {
            for (TemplateStruct.SegmentDef sd : struct.getSegments()) {
                if (sd.getValue() != null && !sd.getValue().isBlank()) {
                    literals.put(sd.getName(), sd.getValue());
                }
            }
        }
        v.put("literals", literals);

        // 与金标对比 —— 简单 toString 比较
        Map<String, Object> diff = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : goldSlots.entrySet()) {
            String key = e.getKey();
            String goldVal = e.getValue() == null ? null : String.valueOf(e.getValue());
            Object got = groups.get(key);
            if (got == null) got = literals.get(key);
            String gotVal = got == null ? null : String.valueOf(got);
            boolean ok = looseEquals(goldVal, gotVal);
            if (!ok) {
                diff.put(key, Map.of("gold", goldVal == null ? "" : goldVal,
                        "got", gotVal == null ? "" : gotVal));
            }
        }
        v.put("diff", diff);
        v.put("diffCount", diff.size());
        return v;
    }

    private static boolean looseEquals(String a, String b) {
        if (a == null && b == null) return true;
        if (a == null || b == null) return false;
        return a.trim().equalsIgnoreCase(b.trim());
    }

    /** 手动触发模板内存快照刷新（运营兜底） */
    @PostMapping("/reload")
    public Result<Void> reload() {
        templateRegistry.reload();
        keywordRecall.invalidate();
        return Result.ok();
    }

    /** 在线正则试算 */
    @PostMapping("/regex-test")
    public Result<RegexTestResponse> regexTest(@Valid @RequestBody RegexTestRequest req) {
        String input = req.getSample();
        String compact = Boolean.FALSE.equals(req.getCompactWhitespace())
                ? input
                : input.replaceAll("\\s+", "");
        Pattern p;
        try {
            p = Pattern.compile(req.getRegex());
        } catch (Exception ex) {
            return Result.ok(RegexTestResponse.builder()
                    .matched(false)
                    .input(input)
                    .compact(compact)
                    .error("regex compile error: " + ex.getMessage())
                    .build());
        }
        Matcher m = p.matcher(compact);
        if (!m.matches()) {
            return Result.ok(RegexTestResponse.builder()
                    .matched(false)
                    .input(input)
                    .compact(compact)
                    .build());
        }
        // 提取所有命名组（Java 标准 API 没有直接列出命名组接口，需通过正则字面量解析）
        List<RegexTestResponse.NamedGroup> groups = new ArrayList<>();
        Matcher nameScan = Pattern.compile("\\(\\?<([A-Za-z][A-Za-z0-9]*)>").matcher(req.getRegex());
        while (nameScan.find()) {
            String name = nameScan.group(1);
            try {
                groups.add(RegexTestResponse.NamedGroup.builder()
                        .name(name)
                        .value(m.group(name))
                        .start(m.start(name))
                        .end(m.end(name))
                        .build());
            } catch (Exception ignore) {
                /* 该命名组不存在或未参与匹配 */
            }
        }
        return Result.ok(RegexTestResponse.builder()
                .matched(true)
                .input(input)
                .compact(compact)
                .groups(groups)
                .build());
    }

    private boolean isValidStatus(String s) {
        return "draft".equals(s) || "pending_review".equals(s) || "active".equals(s) || "archived".equals(s);
    }

    /**
     * 三个 JSON 列（template_struct / required_slots / example_inputs）：空串 → NULL，
     * 并校验非空值是合法 JSON。MySQL JSON 列不接受空串，会抛 truncation 错误。
     */
    private void sanitizeJsonFields(ModelTemplate body) {
        JsonFieldSanitizer.sanitize(json, "templateStruct", body::getTemplateStruct, body::setTemplateStruct);
        JsonFieldSanitizer.sanitize(json, "requiredSlots", body::getRequiredSlots, body::setRequiredSlots);
        JsonFieldSanitizer.sanitize(json, "exampleInputs", body::getExampleInputs, body::setExampleInputs);
    }

    private void validateStruct(String structJson) {
        if (structJson == null || structJson.isBlank()) {
            throw new BizException(ErrorCode.PARAM_INVALID, "templateStruct is required");
        }
        try {
            TemplateStruct s = json.readValue(structJson, TemplateStruct.class);
            if (s.getRegex() == null || s.getRegex().isBlank()) {
                throw new BizException(ErrorCode.PARAM_INVALID, "templateStruct.regex is required");
            }
            try {
                Pattern.compile(s.getRegex());
            } catch (Exception ex) {
                throw new BizException(ErrorCode.PARAM_INVALID, "regex invalid: " + ex.getMessage());
            }
            if (s.getSegments() == null || s.getSegments().isEmpty()) {
                throw new BizException(ErrorCode.PARAM_INVALID, "templateStruct.segments must not be empty");
            }
        } catch (BizException be) {
            throw be;
        } catch (Exception ex) {
            throw new BizException(ErrorCode.PARAM_INVALID, "templateStruct is not valid JSON: " + ex.getMessage());
        }
    }

    private void afterMutation(ModelTemplate t) {
        templateRegistry.reload();
        keywordRecall.invalidate();
        if (t != null) {
            log.info("[AdminTemplate] mutated template_code={}, status={}, registry reloaded",
                    t.getTemplateCode(), t.getStatus());
        }
    }
}

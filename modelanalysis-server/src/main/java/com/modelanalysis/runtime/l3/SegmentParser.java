package com.modelanalysis.runtime.l3;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.modelanalysis.domain.dto.parse.Segment;
import com.modelanalysis.domain.entity.ModelTemplate;
import com.modelanalysis.domain.entity.SlotLookup;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * L3 段位解析器。基于 model_template.template_struct 的命名捕获正则，
 * 对规范化后的输入做匹配，并对每段查 slot_lookup 取业务值。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SegmentParser {

    private final ObjectMapper mapper = new ObjectMapper();
    private final SlotLookupService slotLookupService;
    private final SemanticMatcher semanticMatcher;

    /**
     * 双路径解析：正则路径 + 语义路径，取 required slot 覆盖率更高的结果。
     * 覆盖率相同时，取 confidence 之和更高的。
     */
    public Result parse(ModelTemplate template, String normalized) {
        TemplateStruct struct;
        try {
            struct = mapper.readValue(template.getTemplateStruct(), TemplateStruct.class);
        } catch (Exception ex) {
            log.warn("[SegmentParser] template_struct invalid for template_code={}, err={}",
                    template.getTemplateCode(), ex.getMessage());
            return Result.failed("template_struct invalid");
        }
        if (struct.getRegex() == null || struct.getSegments() == null) {
            return Result.failed("template_struct missing regex or segments");
        }
        // L3 输入做空白压缩（保留 -, /, _ 等结构化分隔符）
        String compact = normalized == null ? "" : normalized.replaceAll("\\s+", "").toUpperCase();
        Pattern p;
        try {
            p = Pattern.compile(struct.getRegex());
        } catch (Exception ex) {
            return Result.failed("template regex invalid: " + ex.getMessage());
        }
        Matcher m = p.matcher(compact);

        // 语义分词（无论正则是否命中都执行，供降级路径使用）
        List<SemanticTokenizer.Token> tokens = SemanticTokenizer.tokenize(compact);

        if (!m.matches()) {
            // 正则未命中 → 语义降级路径（前缀快速过滤）
            String seriesPrefix = getSeriesPrefix(struct);
            if (seriesPrefix != null
                    && !compact.toUpperCase().startsWith(seriesPrefix.toUpperCase())) {
                log.info("[SegmentParser] prefix mismatch compact={} prefix={}", compact, seriesPrefix);
                return Result.notMatched();
            }
            log.info("[SegmentParser] semantic path compact={} tokens={} segDefs={}",
                    compact, tokens.stream().map(t -> t.getText()+":"+t.getTags()).toList(), struct.getSegments().size());
            List<Segment> semSegs = semanticMatcher.match(tokens, struct.getSegments(), new HashMap<>());
            log.info("[SegmentParser] semantic result semSegs={}", semSegs.size());
            if (semSegs.isEmpty()) return Result.notMatched();
            return Result.matched(semSegs, computeMissing(struct.getSegments(), semSegs));
        }

        List<Segment> segments = new ArrayList<>(struct.getSegments().size());
        List<String> missing = new ArrayList<>();

        // 第一遍：收集所有命名捕获组的 raw 值，供 contextFrom 使用
        Map<String, String> rawByName = new HashMap<>();
        for (TemplateStruct.SegmentDef def : struct.getSegments()) {
            if (def.getValue() != null && !def.getValue().isEmpty()) continue;
            if (def.getName() == null || def.getGroupName() == null) continue;
            try {
                String v = m.group(def.getGroupName());
                if (v != null && !v.isEmpty()) rawByName.put(def.getName(), v);
            } catch (Exception ignore) { /* group 不存在 */ }
        }

        // 第二遍：正式解析
        for (TemplateStruct.SegmentDef def : struct.getSegments()) {
            // literal 段
            if (def.getValue() != null && !def.getValue().isEmpty()) {
                segments.add(Segment.builder()
                        .name(def.getName())
                        .raw(def.getValue())
                        .value(def.getValue())
                        .matched(Boolean.TRUE)
                        .confidence(BigDecimal.ONE)
                        .build());
                continue;
            }
            // 命名捕获段
            String raw = null;
            try {
                if (def.getGroupName() != null) {
                    raw = m.group(def.getGroupName());
                }
            } catch (Exception ignore) {
                /* group 不存在 */
            }
            if (raw == null || raw.isEmpty()) {
                if (Boolean.TRUE.equals(def.getRequired())) {
                    missing.add(def.getName());
                }
                continue;
            }

            // 查 slot_lookup
            if (def.getTable() != null) {
                String contextKey = resolveContext(def, rawByName);
                Optional<SlotLookup> hit = slotLookupService.lookup(def.getTable(), contextKey, raw);
                if (hit.isPresent()) {
                    SlotLookup s = hit.get();
                    BigDecimal slotConf = s.getConfidence() == null ? BigDecimal.ONE : s.getConfidence();
                    BigDecimal weighted = weight(slotConf, def.getWeight());
                    segments.add(Segment.builder()
                            .name(def.getName())
                            .raw(raw)
                            .value(s.getParsedValue())
                            .numericValue(s.getNumericValue())
                            .unit(s.getUnit() != null ? s.getUnit() : def.getUnit())
                            .confidence(weighted)
                            .matched(Boolean.TRUE)
                            .tableName(def.getTable())
                            .attributeCode(def.getAttributeCode())
                            .build());
                    continue;
                }
                // 未命中：仍输出 raw，标 matched=false
                segments.add(Segment.builder()
                        .name(def.getName())
                        .raw(raw)
                        .value(raw)
                        .unit(def.getUnitCode() != null ? def.getUnitCode() : def.getUnit())
                        .confidence(new BigDecimal("0.5"))
                        .matched(Boolean.FALSE)
                        .tableName(def.getTable())
                        .attributeCode(def.getAttributeCode())
                        .build());
                continue;
            }
            // 无表段：按 valueType 做类型转换
            segments.add(buildTypedSegment(def, raw));
        }
        Result regexResult = Result.matched(segments, missing);

        // 语义路径
        List<Segment> semanticSegs = semanticMatcher.match(tokens, struct.getSegments(), rawByName);
        Result semanticResult = Result.matched(semanticSegs, computeMissing(struct.getSegments(), semanticSegs));

        // 取覆盖率更高的结果
        return pickBetter(regexResult, semanticResult, struct.getSegments());
    }

    /** 计算语义路径结果中缺失的必填段名列表 */
    private static List<String> computeMissing(List<TemplateStruct.SegmentDef> defs, List<Segment> segs) {
        Set<String> filled = new HashSet<>();
        for (Segment s : segs) if (s.getName() != null) filled.add(s.getName());
        List<String> missing = new ArrayList<>();
        for (TemplateStruct.SegmentDef d : defs) {
            if (Boolean.TRUE.equals(d.getIsRequired()) || Boolean.TRUE.equals(d.getRequired())) {
                if (!filled.contains(d.getName())) missing.add(d.getName());
            }
        }
        return missing;
    }

    /** 取覆盖更高的解析结果（required slot 命中数大 > confidence 和大） */
    private static Result pickBetter(Result r1, Result r2, List<TemplateStruct.SegmentDef> defs) {
        int cov1 = requiredCoverage(r1.getSegments(), defs);
        int cov2 = requiredCoverage(r2.getSegments(), defs);
        if (cov2 > cov1) return r2;
        if (cov1 > cov2) return r1;
        // 覆盖相同：取 confidence 和更高的
        double sum1 = r1.getSegments().stream()
                .mapToDouble(s -> s.getConfidence() == null ? 0 : s.getConfidence().doubleValue()).sum();
        double sum2 = r2.getSegments().stream()
                .mapToDouble(s -> s.getConfidence() == null ? 0 : s.getConfidence().doubleValue()).sum();
        return sum2 > sum1 ? r2 : r1;
    }

    private static int requiredCoverage(List<Segment> segs, List<TemplateStruct.SegmentDef> defs) {
        Set<String> filled = new HashSet<>();
        for (Segment s : segs) if (s.getName() != null && Boolean.TRUE.equals(s.getMatched()))
            filled.add(s.getName());
        int count = 0;
        for (TemplateStruct.SegmentDef d : defs) {
            if (Boolean.TRUE.equals(d.getIsRequired()) || Boolean.TRUE.equals(d.getRequired())) {
                if (filled.contains(d.getName())) count++;
            }
        }
        return count;
    }

    /** 从 segments 中取 series literal 段的值（用于语义路径前缀快速过滤）。 */
    private static String getSeriesPrefix(TemplateStruct struct) {
        if (struct.getSegments() == null) return null;
        for (TemplateStruct.SegmentDef d : struct.getSegments()) {
            if ("series".equals(d.getName()) && d.getValue() != null && !d.getValue().isEmpty()) {
                return d.getValue();
            }
        }
        return null;
    }

    /**
     * 根据 SegmentDef 的 contextFrom / contextPrefix 动态构建 context_key。
     * 若未配置 contextFrom，则使用静态 def.context（向下兼容）。
     */
    private static String resolveContext(TemplateStruct.SegmentDef def, Map<String, String> rawByName) {
        if (def.getContextFrom() != null && !def.getContextFrom().isBlank()) {
            String refRaw = rawByName.get(def.getContextFrom());
            if (refRaw != null && !refRaw.isBlank()) {
                String numeric = extractNumericStr(refRaw);
                String prefix = def.getContextPrefix() != null ? def.getContextPrefix() : "";
                return prefix + "|" + numeric;
            }
        }
        return def.getContext(); // 静态 context 或 null（fallback到"*"）
    }

    /** 从字符串里提取第一个整数数字串，如 "63A" → "63"。 */
    private static String extractNumericStr(String s) {
        java.util.regex.Matcher m = Pattern.compile("(\\d+)").matcher(s);
        return m.find() ? m.group(1) : s;
    }

    /**
     * 无表段按 valueType 做类型解析：int/float 提取数值；str 保留 raw。
     * 仿 0507 {@code _cast_value}。
     */
    private static Segment buildTypedSegment(TemplateStruct.SegmentDef def, String raw) {
        String vt = def.getValueType();
        String unitCode = def.getUnitCode() != null ? def.getUnitCode() : def.getUnit();
        BigDecimal numeric = null;
        String value = raw;

        if ("int".equals(vt)) {
            java.util.regex.Matcher nm = Pattern.compile("(\\d+)").matcher(raw);
            if (nm.find()) {
                try {
                    numeric = new BigDecimal(nm.group(1));
                    value = nm.group(1) + (unitCode != null ? unitCode : "");
                } catch (NumberFormatException ignored) { /* keep raw */ }
            }
        } else if ("float".equals(vt)) {
            java.util.regex.Matcher nm = Pattern.compile("(\\d+(?:\\.\\d+)?)").matcher(raw);
            if (nm.find()) {
                try {
                    numeric = new BigDecimal(nm.group(1));
                    value = nm.group(1) + (unitCode != null ? unitCode : "");
                } catch (NumberFormatException ignored) { /* keep raw */ }
            }
        }

        BigDecimal conf = weight(BigDecimal.ONE, def.getWeight());
        return Segment.builder()
                .name(def.getName())
                .raw(raw)
                .value(value)
                .numericValue(numeric)
                .unit(unitCode)
                .confidence(conf)
                .matched(Boolean.TRUE)
                .attributeCode(def.getAttributeCode())
                .build();
    }

    /** 将 slotLookup confidence 乘以 segmentDef.weight（缺省 1.0）。 */
    private static BigDecimal weight(BigDecimal confidence, Double w) {
        if (w == null || w == 1.0) return confidence;
        return confidence.multiply(BigDecimal.valueOf(w)).min(BigDecimal.ONE);
    }

    @lombok.Getter
    @lombok.AllArgsConstructor
    public static final class Result {
        private final boolean matched;
        private final List<Segment> segments;
        private final List<String> missingSlots;
        private final String error;

        public static Result matched(List<Segment> segments, List<String> missing) {
            return new Result(true, segments, missing, null);
        }

        public static Result notMatched() {
            return new Result(false, List.of(), List.of(), null);
        }

        public static Result failed(String err) {
            return new Result(false, List.of(), List.of(), err);
        }
    }
}

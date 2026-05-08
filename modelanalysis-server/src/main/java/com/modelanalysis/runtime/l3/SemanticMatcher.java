package com.modelanalysis.runtime.l3;

import com.modelanalysis.domain.dto.parse.Segment;
import com.modelanalysis.domain.entity.SlotLookup;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.*;
import java.util.regex.Pattern;

/**
 * L3 语义段位匹配器（仿 0507 {@code core/slot_resolver.py} 语义路径）。
 *
 * <p>算法：
 * <ol>
 *   <li>对 Token 列表与 SegmentDef 列表做打分矩阵</li>
 *   <li>按 score 降序贪心分配（每个 token 只用一次，每个 slot 只填一次）</li>
 *   <li>slot 有 {@code tokenMatchRules.prefer_lookup} 时，优先用 slot_lookup 表查值</li>
 * </ol>
 *
 * <p>打分规则（仿 0507）：
 * <ul>
 *   <li>token 的 tags 与 slot 的 {@code accept_tags} 有交集：+2.0</li>
 *   <li>token.text 匹配 {@code value_regex}：+1.0</li>
 *   <li>最终乘以 {@code slot.weight}（缺省 1.0）</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SemanticMatcher {

    private final SlotLookupService slotLookupService;

    /**
     * 对给定 token 列表与 segment 定义执行语义匹配。
     *
     * @param tokens   由 {@link SemanticTokenizer#tokenize} 生成的 Token 列表
     * @param defs     template_struct.segments（仅处理有 tokenMatchRules 的动态段）
     * @param rawByGroup 正则路径产出的 groupName→raw 映射（供 contextFrom 解析使用）
     * @return 语义路径产出的 Segment 列表（只包含有效命中的段）
     */
    public List<Segment> match(List<SemanticTokenizer.Token> tokens,
                                List<TemplateStruct.SegmentDef> defs,
                                Map<String, String> rawByGroup) {
        // 只处理有 tokenMatchRules 的动态段（literal/series 段跳过）
        List<TemplateStruct.SegmentDef> activeDefs = new ArrayList<>();
        for (TemplateStruct.SegmentDef d : defs) {
            if (d.getTokenMatchRules() != null && d.getGroupName() != null) {
                activeDefs.add(d);
            }
        }
        if (activeDefs.isEmpty() || tokens.isEmpty()) return Collections.emptyList();

        // 过滤掉分隔符 token，只对内容 token 打分
        List<SemanticTokenizer.Token> contentTokens = new ArrayList<>();
        for (SemanticTokenizer.Token t : tokens) {
            if (!t.hasTag("separator")) contentTokens.add(t);
        }

        // 构建 score 矩阵 [defIdx][tokenIdx]
        double[][] scores = new double[activeDefs.size()][contentTokens.size()];
        for (int di = 0; di < activeDefs.size(); di++) {
            TemplateStruct.SegmentDef def = activeDefs.get(di);
            Map<String, Object> rules = def.getTokenMatchRules();
            List<String> acceptTags = getStringList(rules, "accept_tags");
            String valueRegex = getString(rules, "value_regex");
            double w = def.getWeight() != null ? def.getWeight() : 1.0;

            Pattern vp = null;
            if (valueRegex != null) {
                try { vp = Pattern.compile(valueRegex, Pattern.CASE_INSENSITIVE); }
                catch (Exception ignored) { /* invalid regex → skip */ }
            }

            for (int ti = 0; ti < contentTokens.size(); ti++) {
                SemanticTokenizer.Token tok = contentTokens.get(ti);
                double score = 0;
                if (!acceptTags.isEmpty() && tok.hasAnyTag(acceptTags)) score += 2.0;
                if (vp != null && vp.matcher(tok.getText()).matches()) score += 1.0;
                scores[di][ti] = score * w;
            }
        }

        // 贪心分配：按 score 降序，每个 (def, token) 只分配一次
        Set<Integer> usedDef = new HashSet<>();
        Set<Integer> usedTok = new HashSet<>();
        List<int[]> assignments = new ArrayList<>(); // [defIdx, tokenIdx]

        while (true) {
            double best = 0;
            int bestDi = -1, bestTi = -1;
            for (int di = 0; di < activeDefs.size(); di++) {
                if (usedDef.contains(di)) continue;
                for (int ti = 0; ti < contentTokens.size(); ti++) {
                    if (usedTok.contains(ti)) continue;
                    if (scores[di][ti] > best) {
                        best = scores[di][ti];
                        bestDi = di;
                        bestTi = ti;
                    }
                }
            }
            if (bestDi < 0 || best <= 0) break;
            assignments.add(new int[]{bestDi, bestTi});
            usedDef.add(bestDi);
            usedTok.add(bestTi);
        }

        // 构建 Segment 列表
        List<Segment> result = new ArrayList<>();
        for (int[] assign : assignments) {
            TemplateStruct.SegmentDef def = activeDefs.get(assign[0]);
            SemanticTokenizer.Token tok = contentTokens.get(assign[1]);
            String raw = tok.getText();

            // 尝试查表
            if (def.getTable() != null) {
                String contextKey = resolveContext(def, rawByGroup);
                Optional<SlotLookup> hit = slotLookupService.lookup(def.getTable(), contextKey, raw);
                if (hit.isPresent()) {
                    SlotLookup s = hit.get();
                    result.add(Segment.builder()
                            .name(def.getName())
                            .raw(raw)
                            .value(s.getParsedValue())
                            .numericValue(s.getNumericValue())
                            .unit(s.getUnit() != null ? s.getUnit() : def.getUnit())
                            .confidence(s.getConfidence() == null ? BigDecimal.ONE : s.getConfidence())
                            .matched(Boolean.TRUE)
                            .tableName(def.getTable())
                            .attributeCode(def.getAttributeCode())
                            .build());
                    continue;
                }
            }
            // 无表 or 未命中 → 类型感知解析
            result.add(buildTypedSegment(def, raw, tok));
        }
        return result;
    }

    // ------------------------------------------------------------------ helpers

    private String resolveContext(TemplateStruct.SegmentDef def, Map<String, String> rawByGroup) {
        if (def.getContextFrom() != null && !def.getContextFrom().isBlank()) {
            String refRaw = rawByGroup.get(def.getContextFrom());
            if (refRaw != null && !refRaw.isBlank()) {
                String numeric = extractNumericStr(refRaw);
                String prefix = def.getContextPrefix() != null ? def.getContextPrefix() : "";
                return prefix + "|" + numeric;
            }
        }
        return def.getContext();
    }

    private static String extractNumericStr(String s) {
        java.util.regex.Matcher m = Pattern.compile("(\\d+)").matcher(s);
        return m.find() ? m.group(1) : s;
    }

    private static Segment buildTypedSegment(TemplateStruct.SegmentDef def, String raw,
                                              SemanticTokenizer.Token tok) {
        String unitCode = tok.getUnit() != null ? tok.getUnit()
                : (def.getUnitCode() != null ? def.getUnitCode() : def.getUnit());
        String value = tok.getValue() != null ? tok.getValue() + (unitCode != null ? unitCode : "") : raw;
        BigDecimal numeric = null;
        if (tok.getValue() != null) {
            try { numeric = new BigDecimal(tok.getValue()); } catch (NumberFormatException ignored) {}
        }
        return Segment.builder()
                .name(def.getName())
                .raw(raw)
                .value(value)
                .numericValue(numeric)
                .unit(unitCode)
                .confidence(new BigDecimal("0.85"))
                .matched(Boolean.TRUE)
                .attributeCode(def.getAttributeCode())
                .build();
    }

    @SuppressWarnings("unchecked")
    private static List<String> getStringList(Map<String, Object> map, String key) {
        if (map == null) return Collections.emptyList();
        Object v = map.get(key);
        if (v instanceof List) return (List<String>) v;
        return Collections.emptyList();
    }

    private static String getString(Map<String, Object> map, String key) {
        if (map == null) return null;
        Object v = map.get(key);
        return v instanceof String ? (String) v : null;
    }
}

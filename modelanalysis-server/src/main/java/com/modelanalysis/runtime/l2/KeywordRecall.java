package com.modelanalysis.runtime.l2;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.modelanalysis.domain.entity.ModelTemplate;
import com.modelanalysis.runtime.l3.TemplateStruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * W2 临时召回通道：尝试所有 active 模板的主正则，命中即视为召回成功。
 *
 * <p>多模板命中时按 model_template.support 倒序取首个。</p>
 *
 * <p>W6 起将由 L2 多通道（关键词字典 / Lucene 模糊 / Lucene KNN / LLM 兜底）替换。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KeywordRecall {

    private final TemplateRegistry templateRegistry;
    private final ObjectMapper mapper = new ObjectMapper();

    /** templateCode → 已编译 Pattern 的缓存 */
    private final ConcurrentHashMap<String, Pattern> patternCache = new ConcurrentHashMap<>();

    public ModelTemplate match(String normalized, String hintBrand, String hintSeries) {
        if (normalized == null) return null;
        String compact = normalized.replaceAll("\\s+", "");

        List<ModelTemplate> candidates = new ArrayList<>();
        for (ModelTemplate t : templateRegistry.all()) {
            if (hintBrand != null && !hintBrand.isBlank() && !hintBrand.equalsIgnoreCase(t.getBrandCode())) {
                continue;
            }
            if (hintSeries != null && !hintSeries.isBlank() && !hintSeries.equalsIgnoreCase(t.getSeriesCode())) {
                continue;
            }
            Pattern p = compiledPattern(t);
            if (p != null && p.matcher(compact).matches()) {
                candidates.add(t);
            }
        }
        // 第二轮：全正则未命中时，用 seriesCode 前缀做降级召回
        if (candidates.isEmpty()) {
            log.info("[KeywordRecall] pass1 miss, compact='{}', registry_size={}", compact, templateRegistry.all().size());
            for (ModelTemplate t : templateRegistry.all()) {
                if (hintBrand != null && !hintBrand.isBlank() && !hintBrand.equalsIgnoreCase(t.getBrandCode())) continue;
                if (hintSeries != null && !hintSeries.isBlank() && !hintSeries.equalsIgnoreCase(t.getSeriesCode())) continue;
                String s = t.getSeriesCode();
                if (s == null || s.isBlank()) continue;
                String upper = compact.toUpperCase();
                String seriesUpper = s.toUpperCase();
                // 匹配 "NM1-" / "NM1/" / "NM1_" 开头，避免 NM1 误匹配 NM12
                if (upper.startsWith(seriesUpper + "-")
                        || upper.startsWith(seriesUpper + "/")
                        || upper.startsWith(seriesUpper + "_")
                        || upper.equals(seriesUpper)) {
                    candidates.add(t);
                }
            }
        }
        if (candidates.isEmpty()) return null;
        candidates.sort(Comparator.comparingInt((ModelTemplate t) ->
                t.getSupport() == null ? 0 : t.getSupport()).reversed());
        ModelTemplate chosen = candidates.get(0);
        log.info("[KeywordRecall] chosen template={} support={} candidates={}",
                chosen.getTemplateCode(), chosen.getSupport(),
                candidates.stream().map(t -> t.getTemplateCode() + ":" + t.getSupport()).toList());
        return chosen;
    }

    private Pattern compiledPattern(ModelTemplate t) {
        return patternCache.computeIfAbsent(t.getTemplateCode(), code -> {
            try {
                TemplateStruct s = mapper.readValue(t.getTemplateStruct(), TemplateStruct.class);
                if (s.getRegex() == null) return null;
                return Pattern.compile(s.getRegex());
            } catch (Exception ex) {
                log.warn("[KeywordRecall] compile regex failed for {}: {}", code, ex.getMessage());
                return null;
            }
        });
    }

    /** 与 TemplateRegistry.reload 联动，模板更新后需要清掉旧编译 */
    public void invalidate() {
        patternCache.clear();
    }
}

package com.modelanalysis.runtime.l1;

import com.modelanalysis.domain.dto.parse.NormalizeTrace;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

/**
 * L1 规范化主管道：按固定 6 phase 顺序执行。
 *
 * <ul>
 *   <li>charset：先做 NFKC，再依次应用同 phase 的其它字符集规则</li>
 *   <li>其它 phase：纯正则替换</li>
 *   <li>每 phase 输出 before/after/hitRules，trace 信息可选返回</li>
 *   <li>scope 过滤：若规则 scope 形如 brand:xxx / series:xxx，则需上下文 hint 命中才生效</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NormalizePipeline {

    private final NormalizationRuleRegistry registry;

    public NormalizeResult run(NormalizeContext ctx) {
        long t0 = System.currentTimeMillis();
        String original = ctx.getRaw() == null ? "" : ctx.getRaw();
        String current = original;
        List<NormalizeTrace> traces = new ArrayList<>();

        for (String phase : NormalizationRuleRegistry.PHASES) {
            long ts = System.currentTimeMillis();
            String before = current;
            List<String> hits = new ArrayList<>();
            current = applyPhase(phase, before, ctx, hits);
            long cost = System.currentTimeMillis() - ts;
            if (ctx.isTrace() || !before.equals(current)) {
                traces.add(NormalizeTrace.builder()
                        .phase(phase)
                        .before(before)
                        .after(current)
                        .hitRules(hits)
                        .costMs(cost)
                        .build());
            }
        }

        return NormalizeResult.builder()
                .original(original)
                .normalized(current)
                .traces(traces)
                .totalCostMs(System.currentTimeMillis() - t0)
                .build();
    }

    private String applyPhase(String phase, String input, NormalizeContext ctx, List<String> hits) {
        String s = input;
        for (CompiledRule rule : registry.rulesOf(phase)) {
            if (!scopeMatch(rule.scope(), ctx)) {
                continue;
            }
            String prev = s;
            try {
                if (rule.isSpecialNfkc()) {
                    s = Normalizer.normalize(s, Normalizer.Form.NFKC);
                } else {
                    // replaceAll 原生支持 $1 等反向引用
                    s = rule.getPattern().matcher(s).replaceAll(rule.replacement());
                }
            } catch (Exception ex) {
                log.warn("[NormalizePipeline] apply rule {} failed: {}", rule.code(), ex.getMessage());
            }
            if (!prev.equals(s)) {
                hits.add(rule.code());
            }
        }
        return s;
    }

    private static boolean scopeMatch(String scope, NormalizeContext ctx) {
        if (scope == null || scope.isBlank() || "all".equalsIgnoreCase(scope)) {
            return true;
        }
        int idx = scope.indexOf(':');
        if (idx <= 0) {
            return true;
        }
        String type = scope.substring(0, idx).trim();
        String val = scope.substring(idx + 1).trim();
        if ("brand".equalsIgnoreCase(type)) {
            return val.equalsIgnoreCase(ctx.getHintBrand());
        }
        if ("series".equalsIgnoreCase(type)) {
            return val.equalsIgnoreCase(ctx.getHintSeries());
        }
        return true;
    }
}

package com.modelanalysis.runtime.l1;

import com.modelanalysis.domain.entity.NormalizationRule;
import lombok.Getter;

import java.util.regex.Pattern;

/**
 * 已编译的规范化规则。启动时统一编译以避免运行期重复编译。
 */
@Getter
public class CompiledRule {

    private final NormalizationRule raw;
    private final Pattern pattern;
    private final boolean specialNfkc;

    public CompiledRule(NormalizationRule raw) {
        this.raw = raw;
        this.specialNfkc = "__NFKC__".equals(raw.getPattern());
        if (specialNfkc) {
            this.pattern = null;
            return;
        }
        if (raw.getIsRegex() != null && raw.getIsRegex() == 1) {
            this.pattern = Pattern.compile(raw.getPattern());
        } else {
            this.pattern = Pattern.compile(Pattern.quote(raw.getPattern()));
        }
    }

    public String code() {
        return raw.getRuleCode();
    }

    public String category() {
        return raw.getRuleCategory();
    }

    public String scope() {
        return raw.getScope();
    }

    public String replacement() {
        return raw.getReplacement() == null ? "" : raw.getReplacement();
    }

    public Integer priority() {
        return raw.getPriority() == null ? 100 : raw.getPriority();
    }
}

package com.modelanalysis.runtime.l3;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * L3 语义 Tokenizer：将压缩后的型号字符串拆为带语义标签的 Token 列表。
 *
 * <p>仿 0507 项目 {@code core/tokenizer.py} 的标签规则体系。
 * 先按分隔符（{@code - / _ 空格}）切分，再对每个分段打标签。
 *
 * <p>标签含义（优先级从高到低）：
 * <ul>
 *   <li>{@code pole_pattern}       — 3P / 4P / 3P+N / 3P3D</li>
 *   <li>{@code breaking_with_unit} — 50KA / 25kA</li>
 *   <li>{@code current_with_unit}  — 125A / 63A</li>
 *   <li>{@code voltage_with_unit}  — 380V / AC220V</li>
 *   <li>{@code pole_chinese}       — 3极</li>
 *   <li>{@code code_string}        — 5~6位纯数字（NM1 编码串）</li>
 *   <li>{@code digit_letter}       — 63S / 100H</li>
 *   <li>{@code single_letter}      — 单个字母 S / H / N</li>
 *   <li>{@code bare_number}        — 纯数字 63 / 3300</li>
 *   <li>{@code separator}          — 分隔符 - / _</li>
 *   <li>{@code unknown}            — 未匹配任何规则</li>
 * </ul>
 */
public class SemanticTokenizer {

    // ------------------------------------------------------------------ 标签规则（按优先级排列）

    private static final List<TagRule> TAG_RULES = new ArrayList<>();

    static {
        TAG_RULES.add(new TagRule("pole_pattern",
                Pattern.compile("^\\d+P(?:\\d*D|\\+?N)?$", Pattern.CASE_INSENSITIVE)));
        TAG_RULES.add(new TagRule("breaking_with_unit",
                Pattern.compile("^(\\d+)\\s*[kK][aA]$")));
        TAG_RULES.add(new TagRule("current_with_unit",
                Pattern.compile("^(\\d+)[aA]$")));
        TAG_RULES.add(new TagRule("voltage_with_unit",
                Pattern.compile("^(?:AC|DC)?(\\d+)[vV]$", Pattern.CASE_INSENSITIVE)));
        TAG_RULES.add(new TagRule("pole_chinese",
                Pattern.compile("^(\\d+)\u6781$")));
        TAG_RULES.add(new TagRule("code_string",
                Pattern.compile("^\\d{5,6}$")));
        TAG_RULES.add(new TagRule("digit_letter",
                Pattern.compile("^\\d+[A-Za-z]+$")));
        TAG_RULES.add(new TagRule("single_letter",
                Pattern.compile("^[A-Za-z]$")));
        TAG_RULES.add(new TagRule("bare_number",
                Pattern.compile("^\\d+(?:\\.\\d+)?$")));
    }

    // 分隔符：- / _
    private static final Pattern SPLIT_PATTERN = Pattern.compile("([-/_])");

    // ------------------------------------------------------------------ Token

    @Data
    public static class Token {
        private final String text;       // 原始文本（保留分隔符自身）
        private final List<String> tags; // 语义标签（多个）
        private final String value;      // 去单位纯值（可能为 null）
        private final String unit;       // 识别出的单位（可能为 null）

        public boolean hasTag(String tag) {
            return tags.contains(tag);
        }

        public boolean hasAnyTag(List<String> acceptTags) {
            if (acceptTags == null || acceptTags.isEmpty()) return false;
            for (String t : acceptTags) {
                if (tags.contains(t)) return true;
            }
            return false;
        }
    }

    // ------------------------------------------------------------------ 公共入口

    /**
     * 将型号字符串（已大写、去空白）分词并打标签。
     *
     * @param compact 已经 {@code toUpperCase().replaceAll("\\s+", "")} 处理过的型号字符串
     * @return Token 列表（含分隔符 Token）
     */
    public static List<Token> tokenize(String compact) {
        List<Token> result = new ArrayList<>();
        if (compact == null || compact.isEmpty()) return result;

        // 按分隔符切分，保留分隔符本身
        String[] parts = SPLIT_PATTERN.split(compact, -1);
        Matcher sep = SPLIT_PATTERN.matcher(compact);
        List<String> separators = new ArrayList<>();
        while (sep.find()) separators.add(sep.group());

        for (int i = 0; i < parts.length; i++) {
            String segment = parts[i];
            if (!segment.isEmpty()) {
                result.add(classify(segment));
            }
            if (i < separators.size()) {
                // 分隔符本身作为 Token
                result.add(new Token(separators.get(i), List.of("separator"), null, null));
            }
        }
        return result;
    }

    // ------------------------------------------------------------------ 内部分类

    private static Token classify(String text) {
        // 尝试每条规则（按优先级）
        for (TagRule rule : TAG_RULES) {
            Matcher m = rule.pattern.matcher(text);
            if (m.matches()) {
                List<String> tags = new ArrayList<>();
                tags.add(rule.tag);
                // 可能同时具有多标签（如 digit_letter 也可以是 single_letter 的超集）
                if ("digit_letter".equals(rule.tag) && text.length() == 1) {
                    tags.add("single_letter");
                }
                String value = extractValue(text, rule.tag);
                String unit = extractUnitCode(text, rule.tag);
                return new Token(text, tags, value, unit);
            }
        }
        return new Token(text, List.of("unknown"), null, null);
    }

    private static String extractValue(String text, String tag) {
        switch (tag) {
            case "breaking_with_unit":
            case "current_with_unit":
            case "voltage_with_unit":
            case "pole_chinese": {
                Matcher m = Pattern.compile("(\\d+(?:\\.\\d+)?)").matcher(text);
                return m.find() ? m.group(1) : null;
            }
            case "bare_number": return text;
            default: return null;
        }
    }

    private static String extractUnitCode(String text, String tag) {
        switch (tag) {
            case "breaking_with_unit": return "KA";
            case "current_with_unit":  return "A";
            case "voltage_with_unit":  return "V";
            default: return null;
        }
    }

    // ------------------------------------------------------------------ 内部规则结构

    private static class TagRule {
        final String tag;
        final Pattern pattern;
        TagRule(String tag, Pattern pattern) {
            this.tag = tag;
            this.pattern = pattern;
        }
    }
}

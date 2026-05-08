package com.modelanalysis.runtime.induction;

/**
 * 结构签名：将原始字符串抽象成字符类序列，用于第一级聚类粗分桶。
 *
 * <pre>
 *   字母 A-Z / a-z         → 'L'
 *   数字 0-9               → 'D'
 *   连字符 / 斜杠 / 逗号 → 同字面量保留（structural separator）
 *   空格                   → 忽略（已被 L1 压缩）
 *   其它（中文、+、( 等）   → 'S'
 * </pre>
 *
 * <p>同时去重连续相同字符（如 "LLLLDDDD" → "LD"），以容忍长度变化。</p>
 *
 * 例：
 * <pre>
 *   "S204P-C25"   → 抽象 "LDDDL-LDD"          → 去重 "LDL-LD"
 *   "S203M-B16"   → 抽象 "LDDDL-LDD"          → 去重 "LDL-LD"
 *   "BK63N 1P C16A" → 抽象 "LLDDL DL LDDL"   → 去重 "LDLDLDL"（空格已先压缩）
 * </pre>
 */
public final class StructureSignature {

    private static final String STRUCTURAL_KEEP = "-/_,.";

    private StructureSignature() {}

    /** 不去重的"详细签名"，长度等于 compact 后字符数。 */
    public static String detailed(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String compact = raw.replaceAll("\\s+", "");
        StringBuilder sb = new StringBuilder(compact.length());
        for (int i = 0; i < compact.length(); i++) {
            sb.append(classOf(compact.charAt(i)));
        }
        return sb.toString();
    }

    /** 主入口：去重连续相同字符后的"骨架签名"，用于聚类粗分桶。 */
    public static String of(String raw) {
        String detailed = detailed(raw);
        if (detailed.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(detailed.length());
        char prev = 0;
        for (int i = 0; i < detailed.length(); i++) {
            char c = detailed.charAt(i);
            if (c != prev) {
                sb.append(c);
                prev = c;
            }
        }
        return sb.toString();
    }

    /** 字符类映射规则。 */
    public static char classOf(char c) {
        if ((c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')) return 'L';
        if (c >= '0' && c <= '9') return 'D';
        if (STRUCTURAL_KEEP.indexOf(c) >= 0) return c;
        return 'S';
    }
}

package com.modelanalysis.runtime.induction;

import com.modelanalysis.domain.entity.StandardClassify;
import com.modelanalysis.mapper.StandardClassifyMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * S3 模板归纳器："字段定位法"。
 *
 * <p>核心算法：</p>
 * <ol>
 *   <li>选骨架样本（簇内第一个 raw）</li>
 *   <li>对每个金标字段，在骨架的 compact 字符串中精确/宽松定位字符区间</li>
 *   <li>不可定位的字段 → 作字面量段位（如 series="S200M"，型号字面量是 "S204M-..." 不含 S200M）</li>
 *   <li>区间外字符 → 字面量；区间内 → named group + 字符类</li>
 *   <li>用簇内其他样本验证：正则能否命中且 group 值与金标"宽松一致"</li>
 *   <li>confidence = validated / clusterSize；置信度太低不入库</li>
 * </ol>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TemplateInductor {

    private final StandardClassifyMapper classifyMapper;

    /**
     * 候选模板入库下限：簇大小 ≥ 此值才尝试归纳。
     * <p>设为 1 是为了让单例样本（size=1）也产出模板——这些模板虽然没"簇内验证"，
     * 但金标驱动产出的字段定位是确定的；未来出现"同 detailed signature"的新型号
     * 就能精确命中。簇越细 → 模板越多 → 模板库覆盖面越广 → 线上识别力越强。</p>
     * <p>过拟合风险由 4 重保护：literal 安全校验、字面量化收紧召回、phantom 安全校验、buildTemplateCode 唯一约束。</p>
     */
    public static final int MIN_INDUCE_SIZE = 1;

    /** 候选模板入库下限：confidence ≥ 此值才入库为 draft */
    public static final double MIN_CONFIDENCE = 0.6;

    /** 父簇 confidence ≥ 此值时不再做二级细分（已经足够好）。 */
    private static final double NO_SPLIT_THRESHOLD = 0.95;

    /** 二级细分：子组最小大小（< 此值不归纳）。 */
    private static final int MIN_SUB_GROUP_SIZE = 2;

    /**
     * 对一个簇做模板归纳。
     *
     * <p>策略：</p>
     * <ol>
     *   <li>先在整簇上跑骨架枚举得"父候选"</li>
     *   <li>若父候选 confidence ≥ {@value #NO_SPLIT_THRESHOLD} → 直接返回 [father]</li>
     *   <li>否则按 {@link StructureSignature#detailed} 把样本拆成子组，对每个 size≥{@value #MIN_SUB_GROUP_SIZE} 子组单独归纳</li>
     *   <li>对比"子簇候选总覆盖" vs "父候选覆盖"，选覆盖更高的方案</li>
     * </ol>
     *
     * @return 一个或多个候选；空列表表示完全不可归纳（外层用 skip 占位）
     */
    public List<TemplateCandidate> induce(ClusterView cluster) {
        if (cluster.getSize() < MIN_INDUCE_SIZE) {
            return List.of(skip(cluster, "cluster_size_lt_" + MIN_INDUCE_SIZE));
        }
        // 只要 series 有就允许归纳；brand 缺失时由 InductionService 用 series 兜底。
        // 这样 brand_hint=NULL 但 series_label 充实的金标行（如 G65/MCN/PL10/PL9 等"长尾小品牌"）也能产出模板。
        if (cluster.getSeriesMajority() == null) {
            return List.of(skip(cluster, "missing_series"));
        }

        TemplateCandidate father = induceFull(cluster, cluster.getClusterId());
        if (father != null && father.getConfidence() >= NO_SPLIT_THRESHOLD) {
            return List.of(father);
        }

        // 二级细分：按 detailed signature 分组
        Map<String, List<Integer>> subgroups = groupByDetailedSignature(cluster);
        if (subgroups.size() <= 1) {
            // detailed 分组无效（簇内 detailed 同形）→ 退化为按金标低基数字段值组合分组
            // 例：5SU9 簇 8 行 detailed 同形，但 breaking 有 10 和 6 两种 → 按 breaking 拆成 2 组
            subgroups = groupByLowCardinalityGoldFields(cluster);
        }
        if (subgroups.size() <= 1) {
            return father != null ? List.of(father) : List.of(skip(cluster, "no_locatable_groups"));
        }

        List<TemplateCandidate> subCandidates = new ArrayList<>();
        int subIdx = 0;
        for (Map.Entry<String, List<Integer>> e : subgroups.entrySet()) {
            if (e.getValue().size() < MIN_SUB_GROUP_SIZE) continue;
            ClusterView sub = subClusterOf(cluster, e.getValue(),
                    cluster.getClusterId() + "-d" + (++subIdx));
            TemplateCandidate cand = induceFull(sub, sub.getClusterId());
            if (cand != null && cand.getConfidence() >= MIN_CONFIDENCE) {
                subCandidates.add(cand);
            }
        }

        // 比较：哪种方案覆盖更多金标行
        int subTotalValidated = subCandidates.stream().mapToInt(TemplateCandidate::getValidatedCount).sum();
        int fatherValidated = father == null ? 0 : father.getValidatedCount();

        if (subCandidates.isEmpty() || fatherValidated >= subTotalValidated) {
            // 父簇方案更优或子簇无产出
            if (father == null) return List.of(skip(cluster, "no_locatable_groups"));
            if (father.getConfidence() < MIN_CONFIDENCE) {
                father.setSkipReason("confidence_below_" + MIN_CONFIDENCE);
            }
            return List.of(father);
        }
        // 子簇方案更优
        log.info("[TemplateInductor] cluster {} split into {} subs (validated {}>{} father)",
                cluster.getClusterId(), subCandidates.size(), subTotalValidated, fatherValidated);
        return subCandidates;
    }

    /** 整簇骨架枚举归纳。 */
    private TemplateCandidate induceFull(ClusterView cluster, String overrideClusterId) {
        int trySize = Math.min(cluster.getSize(), 8);
        TemplateCandidate best = null;
        for (int i = 0; i < trySize; i++) {
            TemplateCandidate cand = induceWithSkeleton(cluster, i);
            if (cand == null) continue;
            if (best == null || cand.getConfidence() > best.getConfidence()) {
                best = cand;
                if (best.getConfidence() >= 0.999) break;
            }
        }
        if (best != null && overrideClusterId != null) {
            best.setClusterId(overrideClusterId);
        }
        return best;
    }

    /** 按 detailed signature 分组样本下标。 */
    private static Map<String, List<Integer>> groupByDetailedSignature(ClusterView cluster) {
        Map<String, List<Integer>> map = new LinkedHashMap<>();
        for (int i = 0; i < cluster.getSize(); i++) {
            String detailed = StructureSignature.detailed(cluster.getRawSamples().get(i));
            map.computeIfAbsent(detailed, k -> new ArrayList<>()).add(i);
        }
        return map;
    }

    /**
     * 按"金标低基数字段"的值组合分组样本下标。
     *
     * <p>"低基数字段"指簇内该字段 distinct 值数 ≤ {@code max(2, size/3)}——这种字段更可能是
     * 字面量段位（如 breaking、frame_current），值变化少但又不全相同；如果直接整簇归纳会被
     * literal 安全校验拒绝。按这些字段值组合细分能让每个子组内字段值一致。</p>
     *
     * <p>反之 distinct 值数接近 size 的字段（如 current 通常每行不同）被视为 group 字段，
     * 不参与分组键。</p>
     */
    private static Map<String, List<Integer>> groupByLowCardinalityGoldFields(ClusterView cluster) {
        int size = cluster.getSize();
        int threshold = Math.max(2, size / 3);

        // 1) 统计每个字段的 distinct 值数
        Map<String, java.util.Set<String>> distinctMap = new LinkedHashMap<>();
        for (Map<String, String> gold : cluster.getGoldSlotsList()) {
            for (Map.Entry<String, String> e : gold.entrySet()) {
                if (e.getValue() == null) continue;
                distinctMap.computeIfAbsent(e.getKey(), k -> new java.util.HashSet<>()).add(loose(e.getValue()));
            }
        }

        // 2) 选低基数 + 实际有变化的字段作分组键
        java.util.TreeSet<String> keyFields = new java.util.TreeSet<>();
        for (Map.Entry<String, java.util.Set<String>> e : distinctMap.entrySet()) {
            int distinct = e.getValue().size();
            if (distinct >= 2 && distinct <= threshold) {
                keyFields.add(e.getKey());
            }
        }
        if (keyFields.isEmpty()) return Map.of();

        // 3) 按 key 字段值组合分组
        Map<String, List<Integer>> map = new LinkedHashMap<>();
        for (int i = 0; i < cluster.getSize(); i++) {
            Map<String, String> g = cluster.getGoldSlotsList().get(i);
            StringBuilder key = new StringBuilder();
            for (String f : keyFields) {
                key.append(f).append('=').append(loose(g.getOrDefault(f, ""))).append('|');
            }
            map.computeIfAbsent(key.toString(), k -> new ArrayList<>()).add(i);
        }
        return map;
    }

    /** 从父簇切出指定下标集合的子视图。 */
    private static ClusterView subClusterOf(ClusterView parent, List<Integer> indices, String subClusterId) {
        List<Long> ids = new ArrayList<>(indices.size());
        List<String> raws = new ArrayList<>(indices.size());
        List<Map<String, String>> golds = new ArrayList<>(indices.size());
        for (int i : indices) {
            ids.add(parent.getSampleIds().get(i));
            raws.add(parent.getRawSamples().get(i));
            golds.add(parent.getGoldSlotsList().get(i));
        }
        return ClusterView.builder()
                .clusterId(subClusterId)
                .signature(parent.getSignature())
                .brandMajority(parent.getBrandMajority())
                .seriesMajority(parent.getSeriesMajority())
                .slotKeysMajority(parent.getSlotKeysMajority())
                .sampleIds(ids)
                .rawSamples(raws)
                .goldSlotsList(golds)
                .build();
    }

    /** 用簇内指定索引的样本作骨架做归纳。返回 null 表示该骨架不可用（外层会换下一个）。 */
    private TemplateCandidate induceWithSkeleton(ClusterView cluster, int skeletonIdx) {
        String skeletonRaw = cluster.getRawSamples().get(skeletonIdx);
        Map<String, String> skeletonGold = cluster.getGoldSlotsList().get(skeletonIdx);
        String skeletonCompact = skeletonRaw.replaceAll("\\s+", "");

        if (skeletonCompact.isEmpty() || skeletonGold.isEmpty()) return null;

        // 2. 在骨架上定位每个 slot（按 value 长度倒序贪心，避免短字段抢长字段）
        boolean[] occupied = new boolean[skeletonCompact.length()];
        List<TemplateCandidate.GroupSlot> groups = new ArrayList<>();
        Map<String, String> literals = new LinkedHashMap<>();

        skeletonGold.entrySet().stream()
                .sorted((a, b) -> Integer.compare(
                        a.getValue() == null ? 0 : -a.getValue().length(),
                        b.getValue() == null ? 0 : -b.getValue().length()))
                .forEach(e -> {
                    String name = e.getKey();
                    String val = e.getValue();
                    Optional<int[]> loc = locate(skeletonCompact, val, occupied);
                    if (loc.isPresent()) {
                        int[] pos = loc.get();
                        for (int i = pos[0]; i < pos[1]; i++) occupied[i] = true;
                        // 去重：同名时加数字后缀（不用下划线，Java regex 不允许）
                        String gname = sanitizeGroupName(name);
                        final String baseName = gname;
                        long dup = groups.stream().filter(g -> g.getName().startsWith(baseName)).count();
                        if (dup > 0) gname = baseName + (dup + 1);
                        groups.add(new TemplateCandidate.GroupSlot(
                                gname, pos[0], pos[1],
                                inferCharClass(skeletonCompact, pos[0], pos[1])));
                    } else if (val != null && !val.isEmpty()) {
                        literals.put(name, val);
                    }
                });

        if (groups.isEmpty()) return null;

        // 2.1 字面量段位安全校验：literals 来自骨架的金标值。
        //     若簇内有样本该字段值与骨架不同，字面量化会让模板承诺错误字段值（产生跑批 mismatch）。
        //     此处直接放弃这个候选，由外层枚举其他骨架。
        for (Map.Entry<String, String> lit : literals.entrySet()) {
            String fieldName = lit.getKey();
            String fixedValue = lit.getValue();
            for (Map<String, String> goldSlot : cluster.getGoldSlotsList()) {
                String v = goldSlot.get(fieldName);
                if (v == null || v.isBlank()) continue;
                if (!loose(v).equals(loose(fixedValue))) {
                    return null; // 簇内此字段值不一致，字面量化不安全
                }
            }
        }

        // 2.5 收紧召回：检查每个 group 在簇内所有样本中是否同值。
        //     若同值 → 字面量化（用骨架的原 compact 区间字符做正则字面量），避免贪婪通配吞掉其他簇样本。
        List<TemplateCandidate.GroupSlot> keptGroups = new ArrayList<>();
        List<TemplateCandidate.GroupSlot> literalGroupRegions = new ArrayList<>();
        for (TemplateCandidate.GroupSlot g : groups) {
            java.util.Set<String> distinctValues = new java.util.HashSet<>();
            for (Map<String, String> goldSlot : cluster.getGoldSlotsList()) {
                String v = goldSlot.get(g.getName());
                if (v != null && !v.isBlank()) distinctValues.add(loose(v));
            }
            if (distinctValues.size() == 1) {
                String constant = skeletonGold.get(g.getName());
                literals.put(g.getName(), constant);
                literalGroupRegions.add(g);
            } else {
                keptGroups.add(g);
            }
        }
        if (keptGroups.isEmpty() && literalGroupRegions.isEmpty()) return null;

        // 2.6 phantom 占位：raw 簇内同位字符变化但金标无对应字段时，自动加通配 group。
        //     例：S200 系列 raw "S201-C16NA" / "S201-D10NA"，金标无 trip_curve；
        //         此处对 idx 5 ("C"/"D" 变化) 自动加 phantom group [A-Za-z]+，
        //         让正则能在全簇命中，segments 不写 phantom（解析时丢弃这部分内容）。
        List<TemplateCandidate.GroupSlot> phantomGroups = scanPhantomRegions(
                skeletonCompact, cluster, keptGroups, literalGroupRegions);
        for (TemplateCandidate.GroupSlot p : phantomGroups) keptGroups.add(p);

        // 3. 生成正则
        keptGroups.sort(Comparator.comparingInt(TemplateCandidate.GroupSlot::getStart));
        literalGroupRegions.sort(Comparator.comparingInt(TemplateCandidate.GroupSlot::getStart));
        String regex = buildRegex(skeletonCompact, keptGroups, literalGroupRegions);
        Pattern pattern;
        try {
            pattern = Pattern.compile(regex);
        } catch (Exception ex) {
            return null;
        }

        // 4. 验证全簇
        int validated = 0;
        for (int i = 0; i < cluster.getSize(); i++) {
            if (validateOne(pattern, keptGroups, literals,
                    cluster.getRawSamples().get(i),
                    cluster.getGoldSlotsList().get(i))) {
                validated++;
            }
        }
        double confidence = (double) validated / cluster.getSize();

        return TemplateCandidate.builder()
                .clusterId(cluster.getClusterId())
                .clusterSize(cluster.getSize())
                .validatedCount(validated)
                .confidence(confidence)
                .regex(regex)
                .groupSlots(keptGroups)
                .literals(literals)
                .brandCode(cluster.getBrandMajority())
                .seriesCode(cluster.getSeriesMajority())
                .deviceTypeCode(resolveDeviceType(cluster.getSeriesMajority()))
                .centroidText(skeletonRaw)
                .build();
    }

    // ---------- helpers ----------

    /**
     * 扫描骨架占用之外、但簇内同位字符不全相同的连续区间，加 phantom group。
     *
     * <p>仅在簇内所有样本的 compact 长度等于骨架长度时启用——长度不一致的样本无法逐位对齐。
     * 这样能稳定处理变形较小的簇（典型如 S201-C16/S201-D10 这种只在某一字符位变化的情况）。</p>
     */
    private static List<TemplateCandidate.GroupSlot> scanPhantomRegions(
            String skeletonCompact,
            ClusterView cluster,
            List<TemplateCandidate.GroupSlot> keptGroups,
            List<TemplateCandidate.GroupSlot> literalGroupRegions) {
        int len = skeletonCompact.length();

        // 先过滤出可逐位比较的样本（compact 长度与骨架相同）
        List<String> aligned = new ArrayList<>();
        for (String raw : cluster.getRawSamples()) {
            String c = raw.replaceAll("\\s+", "");
            if (c.length() == len) aligned.add(c);
        }
        if (aligned.size() < 2) return List.of();

        boolean[] occupied = new boolean[len];
        for (TemplateCandidate.GroupSlot g : keptGroups) {
            for (int i = g.getStart(); i < g.getEnd(); i++) occupied[i] = true;
        }
        for (TemplateCandidate.GroupSlot g : literalGroupRegions) {
            for (int i = g.getStart(); i < g.getEnd(); i++) occupied[i] = true;
        }

        // 逐位扫描，把"位置 i 在簇内字符不全相同 且 不在 occupied"标记为 phantom 候选
        boolean[] phantomBit = new boolean[len];
        for (int i = 0; i < len; i++) {
            if (occupied[i]) continue;
            char base = skeletonCompact.charAt(i);
            for (String c : aligned) {
                if (c.charAt(i) != base) {
                    phantomBit[i] = true;
                    break;
                }
            }
        }

        // 把连续的 phantom 位合并成区间，每个区间一个 GroupSlot
        List<TemplateCandidate.GroupSlot> phantoms = new ArrayList<>();
        int i = 0;
        int seq = 0;
        while (i < len) {
            if (!phantomBit[i]) { i++; continue; }
            int start = i;
            while (i < len && phantomBit[i]) i++;
            int end = i;
            String charClass = inferCharClass(skeletonCompact, start, end);
            phantoms.add(new TemplateCandidate.GroupSlot(
                    "phantom" + (++seq), start, end, charClass, true));
        }
        return phantoms;
    }

    /** 在 compact 字符串中宽松定位 goldValue 的位置。返回 [start, end)；不可定位返回 empty。 */
    private static Optional<int[]> locate(String compact, String goldValue, boolean[] occupied) {
        if (goldValue == null || goldValue.isEmpty()) return Optional.empty();
        String haystack = compact.toUpperCase();
        String needle = goldValue.toUpperCase();

        // 精确匹配
        Optional<int[]> r = findFirstFree(haystack, needle, occupied);
        if (r.isPresent()) return r;

        // 去尾部单位字母（"1P" → "1"，"16A" → "16"）
        if (needle.length() >= 2 && Character.isLetter(needle.charAt(needle.length() - 1))
                && Character.isDigit(needle.charAt(needle.length() - 2))) {
            String trimmed = needle.replaceAll("[A-Z]+$", "");
            if (!trimmed.isEmpty() && !trimmed.equals(needle)) {
                r = findFirstFree(haystack, trimmed, occupied);
                if (r.isPresent()) return r;
            }
        }

        // 数字字段，goldValue 可能是 "6" 而 compact 是 "06" 这种带前导零（5SY61067CC 一类）
        if (needle.matches("\\d+")) {
            for (int pad = 1; pad <= 2; pad++) {
                String padded = "0".repeat(pad) + needle;
                r = findFirstFree(haystack, padded, occupied);
                if (r.isPresent()) return r;
            }
        }
        return Optional.empty();
    }

    private static Optional<int[]> findFirstFree(String haystack, String needle, boolean[] occupied) {
        if (needle.isEmpty()) return Optional.empty();
        int idx = haystack.indexOf(needle);
        while (idx >= 0) {
            boolean clash = false;
            for (int i = idx; i < idx + needle.length(); i++) {
                if (occupied[i]) { clash = true; break; }
            }
            if (!clash) return Optional.of(new int[]{idx, idx + needle.length()});
            idx = haystack.indexOf(needle, idx + 1);
        }
        return Optional.empty();
    }

    /** 推断字符类用于 group 内通配。 */
    private static String inferCharClass(String compact, int start, int end) {
        boolean allDigit = true, allLetter = true;
        for (int i = start; i < end; i++) {
            char c = compact.charAt(i);
            if (!Character.isDigit(c)) allDigit = false;
            if (!(Character.isLetter(c))) allLetter = false;
        }
        if (allDigit) return "\\d+";
        if (allLetter) return "[A-Za-z]+";
        return "[A-Za-z0-9]+";
    }

    /**
     * 生成完整正则。
     *
     * <p>合并 named-group 区间和"已字面量化"区间后按 start 排序：</p>
     * <ul>
     *   <li>group 区间 → {@code (?<name>charClass)}</li>
     *   <li>literal-group 区间 → 直接用骨架原文 escape 后嵌入（收紧召回）</li>
     *   <li>区间间隙 → 骨架原文 escape</li>
     * </ul>
     */
    private static String buildRegex(String compact,
                                     List<TemplateCandidate.GroupSlot> groups,
                                     List<TemplateCandidate.GroupSlot> literalRegions) {
        // 合并所有区间按 start 排序，标记类型
        List<int[]> all = new java.util.ArrayList<>();
        for (TemplateCandidate.GroupSlot g : groups) all.add(new int[]{g.getStart(), g.getEnd(), 0}); // 0=group
        for (TemplateCandidate.GroupSlot g : literalRegions) all.add(new int[]{g.getStart(), g.getEnd(), 1}); // 1=literal
        all.sort(Comparator.comparingInt(a -> a[0]));

        StringBuilder sb = new StringBuilder("^");
        int cursor = 0;
        for (int[] r : all) {
            sb.append(escapeRegex(compact.substring(cursor, r[0])));
            if (r[2] == 0) {
                TemplateCandidate.GroupSlot g = findGroupByRange(groups, r[0], r[1]);
                sb.append("(?<").append(g.getName()).append(">").append(g.getCharClass()).append(")");
            } else {
                // 字面量化：用骨架原 compact 区间字符
                sb.append(escapeRegex(compact.substring(r[0], r[1])));
            }
            cursor = r[1];
        }
        if (cursor < compact.length()) {
            sb.append(escapeRegex(compact.substring(cursor)));
        }
        sb.append("$");
        return sb.toString();
    }

    private static TemplateCandidate.GroupSlot findGroupByRange(List<TemplateCandidate.GroupSlot> groups, int s, int e) {
        for (TemplateCandidate.GroupSlot g : groups) {
            if (g.getStart() == s && g.getEnd() == e) return g;
        }
        return null;
    }

    private static String escapeRegex(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 4);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ("\\.[]{}()*+-?^$|/".indexOf(c) >= 0) sb.append('\\');
            sb.append(c);
        }
        return sb.toString();
    }

    /** 用模板回放一条样本，校验 group 值与金标宽松一致。 */
    private static boolean validateOne(Pattern pattern,
                                       List<TemplateCandidate.GroupSlot> groups,
                                       Map<String, String> literals,
                                       String raw,
                                       Map<String, String> gold) {
        if (raw == null || gold == null) return false;
        String compact = raw.replaceAll("\\s+", "");
        Matcher m = pattern.matcher(compact);
        if (!m.matches()) return false;

        // group 值与金标对比（phantom group 不参与，因为没有金标对应）
        for (TemplateCandidate.GroupSlot g : groups) {
            if (g.isPhantom()) continue;
            String want = gold.get(g.getName());
            if (want == null) continue;
            String got;
            try {
                got = m.group(g.getName());
            } catch (Exception ex) {
                return false;
            }
            if (!loose(want).equals(loose(got))) return false;
        }
        // 字面量段位也要与金标对比
        for (Map.Entry<String, String> e : literals.entrySet()) {
            String want = gold.get(e.getKey());
            if (want == null) continue;
            if (!loose(want).equals(loose(e.getValue()))) return false;
        }
        return true;
    }

    /**
     * 用簇的 seriesMajority 在 t_standardclassify 里模糊查找设备分类 id。
     * 匹配不到时返回空字符串（避免 NOT NULL 报错）。
     */
    private String resolveDeviceType(String seriesMajority) {
        if (seriesMajority == null || seriesMajority.isBlank()) return "";
        List<StandardClassify> hits = classifyMapper.findByNameLike(seriesMajority.trim());
        if (!hits.isEmpty()) return hits.get(0).getId();
        return "";
    }

    /**
     * 把任意字符串转成合法 Java regex 命名组名。
     * Java 规则：[a-zA-Z][a-zA-Z0-9]* — 不允许下划线！
     * 非 ASCII/非字母数字字符直接跳过；若首字符不是字母则返回 "g"。
     */
    static String sanitizeGroupName(String name) {
        if (name == null || name.isEmpty()) return "g";
        StringBuilder sb = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            boolean ok = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z')
                    || (i > 0 && c >= '0' && c <= '9');
            if (ok) sb.append(c);
        }
        String s = sb.toString();
        if (s.isEmpty() || !Character.isLetter(s.charAt(0))) return "g";
        return s;
    }

    /** 宽松比较：去单位字母 + 大小写归一 + 去前导零。 */
    private static String loose(String s) {
        if (s == null) return "";
        String x = s.trim().toUpperCase().replaceAll("[A-Z]+$", "");
        if (x.matches("\\d+")) x = String.valueOf(Integer.parseInt(x));
        return x;
    }

    private static TemplateCandidate skip(ClusterView cluster, String reason) {
        return TemplateCandidate.builder()
                .clusterId(cluster.getClusterId())
                .clusterSize(cluster.getSize())
                .brandCode(cluster.getBrandMajority())
                .seriesCode(cluster.getSeriesMajority())
                .centroidText(cluster.getCentroidText())
                .skipReason(reason)
                .build();
    }
}

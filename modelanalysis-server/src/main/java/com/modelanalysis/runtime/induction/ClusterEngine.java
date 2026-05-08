package com.modelanalysis.runtime.induction;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.modelanalysis.domain.entity.GoldDataset;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * S1 聚类引擎。简化版："4 元组桶"聚类法。
 *
 * <p>桶键 = (brand_hint, series_label, structureSignature, slotKeysSignature)。
 * 这四个属性都相同的样本天然属于同一模板候选。比纯 n-gram 聚类更稳，
 * 因为我们已经有金标 ground truth。</p>
 *
 * <p>对于 brand_hint 或 series_label 为空的行，使用占位符 "_unknown_" 单独成桶。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ClusterEngine {

    private final ObjectMapper json = new ObjectMapper();

    /** 簇大小阈值：小于此值视为零散簇，跳过模板归纳但仍记录。 */
    public static final int MIN_CLUSTER_SIZE = 3;

    /**
     * 对一组金标行做聚类。
     *
     * @param goldRows gold_dataset 行
     * @return 簇视图列表（按 size 降序）
     */
    public List<ClusterView> cluster(List<GoldDataset> goldRows) {
        Map<String, Bucket> buckets = new LinkedHashMap<>();

        for (GoldDataset row : goldRows) {
            if (row.getModelCode() == null || row.getModelCode().isBlank()) continue;
            Map<String, String> slots = parseGoldSlots(row.getGoldSlotsJson());

            String brand = nz(row.getBrandHint());
            // series 为空时用 materialName 兜底，避免不同设备类型全混入 _unknown_ 同一大桶
            String seriesFallback = (row.getSeriesLabel() != null && !row.getSeriesLabel().isBlank())
                    ? row.getSeriesLabel()
                    : row.getMaterialName();
            String series = nz(seriesFallback);
            // 去重连续字符的骨架签名：让 S201-D10 与 S201-D100 同簇，再由 TemplateInductor 选最佳骨架
            String sig = StructureSignature.of(row.getModelCode());
            String slotKeysSig = slotKeysSignature(slots);

            String bucketKey = brand + "|" + series + "|" + sig + "|" + slotKeysSig;
            Bucket b = buckets.computeIfAbsent(bucketKey, k -> new Bucket(brand, series, sig, slots.keySet()));
            b.add(row, slots);
        }

        AtomicInteger seq = new AtomicInteger(1);
        List<ClusterView> views = new ArrayList<>(buckets.size());
        buckets.values().stream()
                .sorted((a, b) -> Integer.compare(b.size(), a.size()))
                .forEach(b -> views.add(b.toView(String.format("C-%03d", seq.getAndIncrement()))));

        log.info("[ClusterEngine] cluster done: input={}, clusters={}, ge3={}, single={}",
                goldRows.size(),
                views.size(),
                views.stream().filter(v -> v.getSize() >= MIN_CLUSTER_SIZE).count(),
                views.stream().filter(v -> v.getSize() == 1).count());
        return views;
    }

    private static String nz(String s) {
        return s == null || s.isBlank() ? "_unknown_" : s.trim();
    }

    /** 把 slot 键集合排序后拼接，作为桶键的一部分。 */
    private static String slotKeysSignature(Map<String, String> slots) {
        if (slots == null || slots.isEmpty()) return "_noslots_";
        return String.join(",", new TreeSet<>(slots.keySet()));
    }

    private Map<String, String> parseGoldSlots(String slotsJson) {
        if (slotsJson == null || slotsJson.isBlank()) return Map.of();
        try {
            Map<String, Object> raw = json.readValue(slotsJson, new TypeReference<>() {});
            Map<String, String> out = new LinkedHashMap<>();
            raw.forEach((k, v) -> {
                if (v != null) out.put(k, String.valueOf(v));
            });
            return out;
        } catch (Exception ex) {
            return Map.of();
        }
    }

    /** 单个簇的累积器。 */
    private static class Bucket {
        final String brand;
        final String series;
        final String signature;
        final java.util.Set<String> slotKeys;
        final List<Long> ids = new ArrayList<>();
        final List<String> raws = new ArrayList<>();
        final List<Map<String, String>> goldList = new ArrayList<>();

        Bucket(String brand, String series, String signature, java.util.Set<String> slotKeys) {
            this.brand = brand;
            this.series = series;
            this.signature = signature;
            this.slotKeys = new TreeSet<>(slotKeys);
        }

        void add(GoldDataset row, Map<String, String> slots) {
            ids.add(row.getId());
            raws.add(row.getModelCode());
            goldList.add(new HashMap<>(slots));
        }

        int size() {
            return ids.size();
        }

        ClusterView toView(String clusterId) {
            return ClusterView.builder()
                    .clusterId(clusterId)
                    .signature(signature)
                    .brandMajority(brand.equals("_unknown_") ? null : brand)
                    .seriesMajority(series.equals("_unknown_") ? null : series)
                    .slotKeysMajority(new ArrayList<>(slotKeys))
                    .sampleIds(ids)
                    .rawSamples(raws)
                    .goldSlotsList(goldList)
                    .build();
        }
    }
}

package com.modelanalysis.runtime.induction;

import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * S1 聚类输出 + S3 模板归纳输入：簇视图。
 *
 * <p>一个 ClusterView 包含同一品牌+系列+结构签名+gold slot 键集 的一组样本，
 * 这是天然适合归纳成同一个模板的最小单位。</p>
 */
@Data
@Builder
public class ClusterView {

    /** 簇 ID（job 内唯一）。如 "C-001" */
    private String clusterId;

    /** 结构签名 */
    private String signature;

    /** 簇内多数派品牌（来自 brand_hint） */
    private String brandMajority;

    /** 簇内多数派系列（来自 series_label） */
    private String seriesMajority;

    /** 多数派 gold slot 键集合（如 [series, pole, current, breaking, frame_current]） */
    private List<String> slotKeysMajority;

    /** 簇内 gold_dataset.id 列表 */
    private List<Long> sampleIds;

    /** 簇内 model_code 列表（与 sampleIds 对应同序） */
    private List<String> rawSamples;

    /** 簇内 goldSlots 列表（与 sampleIds 对应同序） */
    private List<Map<String, String>> goldSlotsList;

    /** 代表样本（rawSamples 第一个） */
    public String getCentroidText() {
        return rawSamples == null || rawSamples.isEmpty() ? "" : rawSamples.get(0);
    }

    public int getSize() {
        return sampleIds == null ? 0 : sampleIds.size();
    }
}

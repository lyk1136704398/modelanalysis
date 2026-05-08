package com.modelanalysis.runtime.induction;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * S3 模板归纳输出：一个候选模板。
 */
@Data
@Builder
public class TemplateCandidate {

    /** 来源簇 ID，仅用于审核展示 */
    private String clusterId;

    /** 来源簇大小（样本数） */
    private int clusterSize;

    /** 通过验证的样本数（簇内能被该正则正确解析的行数） */
    private int validatedCount;

    /** 置信度 = validatedCount / clusterSize */
    private double confidence;

    /** 自动生成的命名捕获正则（compact 输入） */
    private String regex;

    /** named group 段位列表（按出现顺序） */
    private List<GroupSlot> groupSlots;

    /** 字面量段位（无法在 raw 中定位的金标字段，作常量段位） */
    private Map<String, String> literals;

    /** 推断的 brand_code（来自簇 brandMajority） */
    private String brandCode;

    /** 推断的 series_code（来自簇 seriesMajority） */
    private String seriesCode;

    /** 推断的 device_type_code，目前固定 mcb */
    private String deviceTypeCode;

    /** 簇代表样本（写入 example_inputs） */
    private String centroidText;

    /** 推荐的 templateCode，由 InductionService 填充 */
    private String templateCode;

    /** 是否落地为 model_template 草稿 */
    private boolean drafted;

    /** 不能落地的原因 */
    private String skipReason;

    /**
     * 一个命名捕获 slot 在骨架样本中的位置 + 字符类。
     */
    @Data
    @AllArgsConstructor
    public static class GroupSlot {
        private String name;
        private int start;
        private int end;
        /** "\\d+" / "[A-Z]+" / "\\w+" / "[A-Z0-9]+" 等 */
        private String charClass;
        /**
         * phantom=true 表示算法自动添加的"骨架补位 group"——
         * raw 簇内此位字符变化但金标里没有对应字段，仅用于让正则在簇内全样本可命中，
         * 不会写进 segments，也不参与字段一致性验证。
         */
        private boolean phantom;

        public GroupSlot(String name, int start, int end, String charClass) {
            this(name, start, end, charClass, false);
        }
    }

    public Map<String, String> getLiterals() {
        return literals == null ? new LinkedHashMap<>() : literals;
    }
}

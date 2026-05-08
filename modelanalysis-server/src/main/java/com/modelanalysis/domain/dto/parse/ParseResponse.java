package com.modelanalysis.domain.dto.parse;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Data;

import java.util.List;
import java.util.Map;

@Data
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ParseResponse {

    private String raw;
    private String normalized;
    private Long templateId;
    private String templateCode;
    private String brandCode;
    private String seriesCode;
    private String deviceTypeCode;
    /** 召回通道：dict / fuzzy / vector / llm；W2 阶段固定为 dict */
    private String channel;
    private List<Segment> segments;
    /** 仅 trace=true 返回 */
    private List<NormalizeTrace> traces;
    /** 仅 partial 模式返回 */
    private List<String> missingSlots;
    private List<String> suggestedQuestions;
    private Integer totalMs;

    /**
     * 若 {@code raw} 在金标数据集中存在，则回传金标参考值，前端可做「金标 vs 抽取」对比，
     * 特别用于对 LLM 兜底结果进行可视化校验。
     * <p>格式（平坦化 slot 值）：</p>
     * <pre>{
     *   "id": 123, "rowNo": 5, "sourceFile": "xxx.xlsx",
     *   "slots": { "series": "iC65", "current": "16A", "pole": "1P", "curve": "C", ... }
     * }</pre>
     */
    private Map<String, Object> goldReference;
}

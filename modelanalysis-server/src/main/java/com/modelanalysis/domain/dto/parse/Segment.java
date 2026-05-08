package com.modelanalysis.domain.dto.parse;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

@Data
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Segment {

    /** 段位名（slot 业务名，例如 series / breaking / trip_curve / current / pole） */
    private String name;
    /** 该段在输入中匹配到的原始片段 */
    private String raw;
    /** 解析后的标准化值（如 "C16" → "16A"） */
    private String value;
    /** 数值字段（可空，例：current=16） */
    private BigDecimal numericValue;
    /** 单位（可空，例：A / kA / P） */
    private String unit;
    /** 0 ~ 1 */
    private BigDecimal confidence;
    /** 是否在 slot_lookup 中找到该字符；为 false 时一般是 fixed/literal 段或未命中 */
    private Boolean matched;
    /** 命中的 slot_lookup 表名（如 iC65_BREAKING） */
    private String tableName;
    /** 标准属性编码（如 Prop_Current_Shell_Frame），对应 TemplateStruct.SegmentDef.attributeCode */
    private String attributeCode;
}

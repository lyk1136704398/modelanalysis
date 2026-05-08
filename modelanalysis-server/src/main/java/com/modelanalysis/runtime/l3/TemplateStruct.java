package com.modelanalysis.runtime.l3;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * model_template.template_struct JSON 反序列化目标。
 *
 * <pre>
 * {
 *   "regex": "^iC65(?&lt;breaking&gt;[NHL])\\s*(?&lt;curve&gt;[BCDKZ])(?&lt;current&gt;\\d{1,3})\\s*(?&lt;pole&gt;[1-4])P$",
 *   "segments": [
 *     {"name":"series","value":"iC65"},
 *     {"name":"breaking","groupName":"breaking","table":"iC65_BREAKING"},
 *     {"name":"curve","groupName":"curve","table":"iC65_TRIP_CURVE"},
 *     {"name":"current","groupName":"current","table":"iC65_CURRENT"},
 *     {"name":"pole","groupName":"pole","table":"iC65_POLE"}
 *   ]
 * }
 * </pre>
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class TemplateStruct {

    /** 模板主正则；前置已去除空白后整串匹配 */
    private String regex;
    private List<SegmentDef> segments;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class SegmentDef {
        /** 段位业务名（series / breaking / current / pole） */
        private String name;
        /** literal/常量值，存在则不需要从输入抽取 */
        private String value;
        /** 命名捕获组名，与 regex 的 (?&lt;xxx&gt;) 对应 */
        private String groupName;
        /** slot_lookup.table_name，缺省时不查表（保留原值） */
        private String table;
        /** slot_lookup.context_key，缺省走 "*" */
        private String context;
        /**
         * 动态上下文：引用同模板内另一个 segment 的 name，
         * 运行时取该 segment 的 raw 值，与 contextPrefix 拼成 context_key。
         * 例：contextFrom="壳架电流", contextPrefix="NM1" →
         *     context_key = "NM1|63"（当壳架电流 raw="63"时）
         */
        private String contextFrom;
        /** 与 contextFrom 配合，context_key = contextPrefix + "|" + numericOf(raw) */
        private String contextPrefix;
        /** 是否必填，缺失时进 partial 询问 */
        private Boolean required;
        /** 单位（fallback，仅当 slot_lookup 未给出 unit 时用） */
        private String unit;
        /** 标准属性编码，对应 propName（如 Prop_Current_Shell_Frame） */
        private String attributeCode;
        /** 值类型：str / int / float / lookup */
        private String valueType;
        /** 单位编码：A / KA / P / V 等 */
        private String unitCode;
        /** 信心权重，默认 1.0 */
        private Double weight;
        /** 是否必填（语义路径专用，与 required 字段含义相同，保持两者同步） */
        private Boolean isRequired;
        /** 语义 token 匹配规则（accept_tags / value_regex / prefer_lookup 等） */
        private Map<String, Object> tokenMatchRules;
    }
}

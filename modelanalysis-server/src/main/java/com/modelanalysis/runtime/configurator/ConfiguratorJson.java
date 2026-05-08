package com.modelanalysis.runtime.configurator;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * 系列配置 JSON 的反序列化 DTO。
 * 对应用户提供的 attribute_list + rel + customInfo + 系列元数据。
 */
@Data
@JsonIgnoreProperties(ignoreUnknown = true)
public class ConfiguratorJson {

    @JsonProperty("attribute_list")
    private List<AttributeDef> attributeList;

    /** 条件依赖：key字段值 → 被依赖字段的可选子集（MVP 阶段仅存储不影响正则） */
    private RelDef rel;

    /** 固定输出字段，如 {"额定电压等级": "AC220/380V..."} */
    private Map<String, String> customInfo;

    @JsonProperty("s_id")
    private Integer sId;
    @JsonProperty("p_id")
    private Integer pId;
    @JsonProperty("s_name")
    private String sName;
    @JsonProperty("stName")
    private String stName;
    @JsonProperty("series_prefix")
    private String seriesPrefix;
    private String production;

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class AttributeDef {
        /** 1=参与型号码，0=仅注释 */
        private int relName;
        /** 与上一段之间的连接字符（可含中文标签，如 " 分励电压:"） */
        private String connectChar;
        private String propName;
        @JsonProperty("output_name")
        private String outputName;
        @JsonProperty("std_name")
        private String stdName;
        private List<Option> options;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class Option {
        /** 出现在型号码中的代码字符串，空串/"null" 表示该选项不在码中 */
        private String optCode;
        private String optName;
        /** 标准化输出值 */
        private String stValue;
        private String optValue;
    }

    @Data
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RelDef {
        private String key;
        private String value;
        /** key的optCode → (被依赖字段optCode → 含义) */
        private Map<String, Map<String, String>> options;
    }
}

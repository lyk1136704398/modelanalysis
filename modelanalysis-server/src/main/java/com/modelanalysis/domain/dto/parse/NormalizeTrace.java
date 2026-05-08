package com.modelanalysis.domain.dto.parse;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
@JsonInclude(JsonInclude.Include.NON_NULL)
public class NormalizeTrace {

    /** L1 phase 编码：charset/confusable/separator/noise/segment/did_you_mean */
    private String phase;
    private String before;
    private String after;
    /** 命中的 rule_code 列表 */
    private List<String> hitRules;
    private Long costMs;
}

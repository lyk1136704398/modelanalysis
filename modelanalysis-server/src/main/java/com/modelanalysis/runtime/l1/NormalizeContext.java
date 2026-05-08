package com.modelanalysis.runtime.l1;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class NormalizeContext {

    private String raw;
    /** 来自请求的可选品牌 hint，用于按 scope=brand:xxx 过滤规则 */
    private String hintBrand;
    /** 来自请求的可选系列 hint，用于按 scope=series:xxx 过滤规则 */
    private String hintSeries;
    /** trace 开关 */
    private boolean trace;
}

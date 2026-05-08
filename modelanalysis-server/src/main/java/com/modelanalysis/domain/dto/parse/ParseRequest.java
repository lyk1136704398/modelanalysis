package com.modelanalysis.domain.dto.parse;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ParseRequest {

    @NotBlank(message = "raw is required")
    @Size(max = 512, message = "raw too long")
    private String raw;

    /** 是否在响应中返回完整规范化与召回轨迹（前端 trace 开关） */
    private Boolean trace = Boolean.FALSE;

    /** 可选：明确指定品牌（提升模板命中率） */
    private String hintBrand;

    /** 可选：明确指定系列 */
    private String hintSeries;
}

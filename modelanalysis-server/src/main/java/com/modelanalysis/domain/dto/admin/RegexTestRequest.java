package com.modelanalysis.domain.dto.admin;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class RegexTestRequest {
    @NotBlank
    private String regex;
    @NotBlank
    private String sample;
    /** 是否对 sample 先做空白压缩（与 L3 解析路径保持一致） */
    private Boolean compactWhitespace = Boolean.TRUE;
}

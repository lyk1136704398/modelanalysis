package com.modelanalysis.domain.dto.admin;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.List;

@Data
public class SlotLookupBulkRequest {
    @NotBlank
    private String tableName;
    private String contextKey;
    /** 多行文本：每行 "rawChar,parsedValue,numericValue,unit"（后两项可为空） */
    private List<String> lines;
    /** 已存在时是否覆盖（默认 false：跳过） */
    private Boolean overwrite = Boolean.FALSE;
}

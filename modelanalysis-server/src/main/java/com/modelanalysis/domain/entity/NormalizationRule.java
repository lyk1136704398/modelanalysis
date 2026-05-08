package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("normalization_rule")
public class NormalizationRule {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String ruleCategory;
    private String ruleCode;
    private String pattern;
    private String replacement;
    private String contextCondition;
    private String scope;
    private Integer priority;
    private Integer isRegex;
    private Integer preserveCase;
    private String status;
    private String remark;
    private String source;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;

    @Version
    private Integer version;
}

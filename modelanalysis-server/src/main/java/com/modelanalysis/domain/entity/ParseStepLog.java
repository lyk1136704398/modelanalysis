package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("parse_step_log")
public class ParseStepLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String traceId;
    private String step;
    private String beforeText;
    private String afterText;
    /** JSON 数组：命中的 rule_code 列表 */
    private String hitRules;
    /** JSON：阶段附加数据 */
    private String payload;
    private Integer costMs;
    private LocalDateTime createdAt;
}

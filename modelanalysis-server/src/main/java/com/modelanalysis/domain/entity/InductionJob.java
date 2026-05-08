package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 自动建模管道作业（W3）。
 * 每次触发 S0/S1/S2/S3 等阶段都创建一条 induction_job 记录。
 */
@Data
@TableName("induction_job")
public class InductionJob {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String jobCode;
    /** s0/s1/s2/s3/s4/s5/s6 或 full */
    private String stage;
    /** pending/running/success/failed/canceled */
    private String status;
    private String params;
    /** JSON: 阶段输出与统计 */
    private String reportJson;
    private Integer progress;
    private Integer total;
    private Integer processed;
    private String errMessage;
    private String triggeredBy;

    private LocalDateTime startedAt;
    private LocalDateTime finishedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

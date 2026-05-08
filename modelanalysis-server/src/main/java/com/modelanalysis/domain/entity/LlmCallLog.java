package com.modelanalysis.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * LLM 调用日志，对应表 {@code llm_call_log}。
 *
 * <p>为追溯每一次 LLM 调用：用途（兜底解析/模板精修）、模型、token 用量、延迟、状态。</p>
 */
@Data
@TableName("llm_call_log")
public class LlmCallLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String traceId;
    /** {@code fallback_parse / template_refine / healthcheck ...} */
    private String purpose;
    private String model;
    private String promptHash;
    private String promptExcerpt;
    private String responseExcerpt;
    private Long inputTokens;
    private Long outputTokens;
    private Integer latencyMs;
    /** {@code ok / fail / timeout} */
    private String status;
    private String errCode;
    private String errMessage;
    private BigDecimal costRmb;
    private LocalDateTime createdAt;
}

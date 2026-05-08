package com.modelanalysis.llm;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class LlmRequest {
    /** 系统消息 */
    private String system;
    /** 用户消息 */
    private String user;
    /** 期望输出 JSON Schema（可空：纯文本输出） */
    private String jsonSchema;
    /** 业务用途，用于日志归类，例如 template_refine / fallback_parse */
    private String purpose;
    /** 业务关联 traceId */
    private String traceId;
    /** 期望温度，默认 0.0 走最贪婪解码 */
    @Builder.Default
    private Double temperature = 0.0;
    /** 模型覆盖（默认用配置 parse-model） */
    private String modelOverride;
}

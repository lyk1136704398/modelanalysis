package com.modelanalysis.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "modelanalysis.llm")
public class LlmProperties {

    private String provider = "dashscope";
    private String apiKey;
    private String parseModel = "qwen-plus";
    private String embeddingModel = "text-embedding-v3";
    private int embeddingDim = 1024;
    private int timeoutMs = 8000;
    private int maxRetries = 2;

    /** W7 LLM 兜底子配置 */
    private Fallback fallback = new Fallback();

    @Data
    public static class Fallback {
        /** 是否启用兜底（关闭后 ParseService 走原有抛错路径） */
        private boolean enabled = true;
        /** LLM 输出 confidence 低于此阈值视为 unknown，不返回业务 segments */
        private double minConfidence = 0.6;
        /** prompt 内最多附带几个候选模板（按 hint 过滤后取头部） */
        private int maxCandidateTemplates = 8;
        /** 兜底失败时是否落 outlier_record（便于后续 W3 重跑） */
        private boolean writeOutlier = true;
        /** 单次兜底是否走异步日志（默认同步落库，便于排查） */
        private boolean asyncLog = false;
        /** 同 raw 在该秒数内不重复调用 LLM（0 表示不缓存）。借用 spring-cache，用 raw+hint 作 key */
        private int cacheTtlSeconds = 600;
    }
}

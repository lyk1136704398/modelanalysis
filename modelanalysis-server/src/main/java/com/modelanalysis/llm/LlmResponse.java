package com.modelanalysis.llm;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class LlmResponse {

    private String model;
    /** 原始文本输出 */
    private String rawText;
    /** 若开启 JSON 模式，已解析为 Map 的对象（外层用 Object 以兼容嵌套） */
    private Object parsedJson;
    private long latencyMs;
    private long inputTokens;
    private long outputTokens;
    private String requestId;
    private String finishReason;
}

package com.modelanalysis.common.api;

import lombok.Getter;

/**
 * 全局错误码。
 *
 * <ul>
 *   <li>0       OK</li>
 *   <li>1xxx    参数 / 协议</li>
 *   <li>2xxx    解析业务</li>
 *   <li>3xxx    管道 / 建模</li>
 *   <li>4xxx    LLM / 外部依赖</li>
 *   <li>5xxx    系统级</li>
 * </ul>
 */
@Getter
public enum ErrorCode {

    OK(0, "ok"),

    BAD_REQUEST(1001, "bad request"),
    PARAM_INVALID(1002, "param invalid"),
    NOT_FOUND(1004, "resource not found"),
    UNAUTHORIZED(1401, "unauthorized"),
    FORBIDDEN(1403, "forbidden"),
    METHOD_NOT_ALLOWED(1405, "method not allowed"),

    PARSE_NO_TEMPLATE(2001, "no matched template"),
    PARSE_PARTIAL_MISSING(2002, "required slot missing, please clarify"),
    PARSE_FEEDBACK_OVERLOAD(2003, "feedback queue overloaded, retry later"),

    PIPELINE_QUALITY_GATE_FAIL(3001, "data quality gate failed"),
    PIPELINE_JOB_RUNNING(3002, "another job is running"),
    PIPELINE_JOB_NOT_FOUND(3003, "pipeline job not found"),

    LLM_CALL_FAIL(4001, "llm call failed"),
    LLM_TIMEOUT(4002, "llm timeout"),
    LLM_BUDGET_EXCEEDED(4003, "llm daily budget exceeded"),
    LLM_API_KEY_MISSING(4004, "DASHSCOPE_API_KEY not configured"),

    INTERNAL_ERROR(5000, "internal error"),
    DB_ERROR(5001, "database error"),
    REDIS_ERROR(5002, "redis error");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}

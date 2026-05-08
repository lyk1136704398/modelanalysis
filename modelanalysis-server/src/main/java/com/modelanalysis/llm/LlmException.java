package com.modelanalysis.llm;

import com.modelanalysis.common.api.ErrorCode;
import com.modelanalysis.common.exception.BizException;

public class LlmException extends BizException {

    public LlmException(String detail) {
        super(ErrorCode.LLM_CALL_FAIL, detail);
    }

    public LlmException(String detail, Throwable cause) {
        super(ErrorCode.LLM_CALL_FAIL, cause);
    }

    public static LlmException timeout(Throwable cause) {
        return new LlmException("timeout: " + cause.getMessage(), cause);
    }
}

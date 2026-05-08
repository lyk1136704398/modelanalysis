package com.modelanalysis.common.exception;

import com.modelanalysis.common.api.ErrorCode;
import lombok.Getter;

/**
 * 业务异常。所有可预期的业务失败统一抛此类。
 */
@Getter
public class BizException extends RuntimeException {

    private final int code;
    private final String detail;

    public BizException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.code = errorCode.getCode();
        this.detail = null;
    }

    public BizException(ErrorCode errorCode, String detail) {
        super(detail == null ? errorCode.getMessage() : errorCode.getMessage() + " | " + detail);
        this.code = errorCode.getCode();
        this.detail = detail;
    }

    public BizException(ErrorCode errorCode, Throwable cause) {
        super(errorCode.getMessage(), cause);
        this.code = errorCode.getCode();
        this.detail = cause == null ? null : cause.getMessage();
    }
}

package com.zync.common.exception;

import lombok.Getter;

/**
 * Custom API exception thrown by service layer.
 * Carries an {@link ErrorCode} and optional detail message.
 *
 * <pre>
 * throw new ApiException(ErrorCode.USERNAME_TAKEN);
 * throw new ApiException(ErrorCode.VALIDATION_ERROR, "password too weak");
 * </pre>
 */
@Getter
public class ApiException extends RuntimeException {

    private final ErrorCode errorCode;
    private final String detail;

    public ApiException(ErrorCode errorCode) {
        super(errorCode.getDefaultMessage());
        this.errorCode = errorCode;
        this.detail = null;
    }

    public ApiException(ErrorCode errorCode, String detail) {
        super(detail != null ? detail : errorCode.getDefaultMessage());
        this.errorCode = errorCode;
        this.detail = detail;
    }
}


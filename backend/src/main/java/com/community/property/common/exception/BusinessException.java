package com.community.property.common.exception;

import lombok.Getter;

/**
 * 业务异常：status 即为返回的 HTTP 状态码（400 / 401 / 403 / 404 / 409 等）。
 */
@Getter
public class BusinessException extends RuntimeException {

    private final int status;
    private final int code;

    public BusinessException(String message) {
        this(400, message);
    }

    public BusinessException(int status, String message) {
        super(message);
        this.status = status;
        this.code = status;
    }

    public static BusinessException badRequest(String message) {
        return new BusinessException(400, message);
    }

    public static BusinessException unauthorized(String message) {
        return new BusinessException(401, message);
    }

    public static BusinessException forbidden(String message) {
        return new BusinessException(403, message);
    }

    public static BusinessException notFound(String message) {
        return new BusinessException(404, message);
    }

    public static BusinessException conflict(String message) {
        return new BusinessException(409, message);
    }
}

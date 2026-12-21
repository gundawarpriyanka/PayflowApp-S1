package com.payflow.common.web;

import org.springframework.http.HttpStatus;

/**
 * Business error that is rendered as an RFC 9457 problem+json body with a stable {@code code}.
 */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String detail) {
        super(detail);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() { return status; }
    public String getCode() { return code; }

    public static ApiException badRequest(String detail) { return new ApiException(HttpStatus.BAD_REQUEST, "validation_error", detail); }
    public static ApiException unauthorized(String detail) { return new ApiException(HttpStatus.UNAUTHORIZED, "unauthorized", detail); }
    public static ApiException forbidden(String detail) { return new ApiException(HttpStatus.FORBIDDEN, "forbidden", detail); }
    public static ApiException notFound(String detail) { return new ApiException(HttpStatus.NOT_FOUND, "not_found", detail); }
    public static ApiException conflict(String code, String detail) { return new ApiException(HttpStatus.CONFLICT, code, detail); }
}

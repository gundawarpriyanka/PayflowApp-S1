package com.galaxyhub.common;

import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Uniform error body: {"error":{"code":"...","message":"...","fields":{...},"requestId":"..."}} */
public record ErrorBody(Error error) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Error(String code, String message, Map<String, String> fields, String requestId) {}

    public static ErrorBody of(String code, String message, Map<String, String> fields, String requestId) {
        return new ErrorBody(new Error(code, message, fields, requestId));
    }

    /** Hand-written JSON for filters that run outside Spring MVC. */
    public static String json(String code, String message, String requestId) {
        return "{\"error\":{\"code\":\"" + esc(code) + "\",\"message\":\"" + esc(message) + "\""
                + (requestId == null ? "" : ",\"requestId\":\"" + esc(requestId) + "\"") + "}}";
    }

    private static String esc(String s) {
        return s == null ? "" : s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}

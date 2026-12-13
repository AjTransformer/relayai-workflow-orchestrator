package com.relayai.common.exception;

import java.util.Map;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.converter.HttpMessageNotReadableException;

public class ApiError extends RuntimeException {
    private final int status;
    private final String code;

    public ApiError(int status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public static ApiError invalid(String code, String message) { return new ApiError(400, code, message); }
    public static ApiError missing(String resource) { return new ApiError(404, "not_found", resource + " not found"); }
    public static ApiError conflict(String message) { return new ApiError(409, "conflict", message); }
    public Map<String, Object> body() { return Map.of("error", Map.of("message", getMessage(), "code", code)); }

    @RestControllerAdvice
    static class Handler {
        @ExceptionHandler(ApiError.class)
        ResponseEntity<?> error(ApiError e) { return ResponseEntity.status(e.status).body(e.body()); }

        @ExceptionHandler(HttpMessageNotReadableException.class)
        ResponseEntity<?> unreadable() { return error(invalid("invalid_json", "A valid JSON request body is required")); }
    }
}

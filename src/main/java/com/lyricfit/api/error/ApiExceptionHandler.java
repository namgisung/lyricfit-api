package com.lyricfit.api.error;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/**
 * 모든 오류를 하나의 모양으로 통일한다.
 * 프론트는 { "error": { code, message, retryable } } 만 보면 된다.
 */
@RestControllerAdvice
public class ApiExceptionHandler {

    public record ApiError(String code, String message, boolean retryable) {}

    public record ErrorBody(ApiError error) {}

    /** 도메인 오류를 던질 때 쓰는 예외 */
    public static class ApiException extends RuntimeException {
        private final HttpStatus status;
        private final String code;
        private final boolean retryable;

        public ApiException(HttpStatus status, String code, String message, boolean retryable) {
            super(message);
            this.status = status;
            this.code = code;
            this.retryable = retryable;
        }

        public HttpStatus status() {
            return status;
        }

        public String code() {
            return code;
        }

        public boolean retryable() {
            return retryable;
        }
    }

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ErrorBody> handleApi(ApiException e) {
        return ResponseEntity.status(e.status())
                .body(new ErrorBody(new ApiError(e.code(), e.getMessage(), e.retryable())));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorBody> handleInvalid(MethodArgumentNotValidException e) {
        String detail = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .orElse("요청 형식이 올바르지 않습니다");
        return ResponseEntity.badRequest()
                .body(new ErrorBody(new ApiError("INVALID_REQUEST", detail, false)));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorBody> handleNotFound(NoResourceFoundException e) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(new ErrorBody(new ApiError("NOT_FOUND", "요청한 경로가 없습니다", false)));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorBody> handleUnknown(Exception e) {
        // 스택트레이스를 클라이언트에 노출하지 않는다. 로그로만 남긴다.
        org.slf4j.LoggerFactory.getLogger(ApiExceptionHandler.class)
                .error("처리되지 않은 예외", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ErrorBody(new ApiError("INTERNAL_ERROR", "서버 오류가 발생했습니다", true)));
    }
}

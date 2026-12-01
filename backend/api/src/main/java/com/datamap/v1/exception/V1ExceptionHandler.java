package com.datamap.v1.exception;

import com.datamap.v1.filter.V1HeadersFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.Map;

/**
 * Exception handler scoped strictly to /api/v1 controllers per API Contract v1.0 Section 8.
 * Never logs or echoes raw cell values.
 */
@RestControllerAdvice(basePackages = "com.datamap.v1.controller")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class V1ExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(V1ExceptionHandler.class);

    @ExceptionHandler(V1ApiException.class)
    public ResponseEntity<V1ErrorEnvelope> handleV1Api(V1ApiException ex, HttpServletRequest request) {
        String reqId = V1HeadersFilter.getRequestId(request);
        log.warn("v1 error [{}] request_id={}: {}", ex.getCode(), reqId, ex.getMessage());
        return ResponseEntity.status(ex.getCode().getStatus())
            .body(new V1ErrorEnvelope(ex.getCode().name(), ex.getMessage(), reqId, ex.getDetails()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<V1ErrorEnvelope> handleMaxUpload(MaxUploadSizeExceededException ex, HttpServletRequest request) {
        String reqId = V1HeadersFilter.getRequestId(request);
        log.warn("v1 upload size exceeded request_id={}", reqId);
        return ResponseEntity.status(V1ErrorCode.FILE_TOO_LARGE.getStatus())
            .body(new V1ErrorEnvelope(
                V1ErrorCode.FILE_TOO_LARGE.name(),
                "Uploaded file exceeds the 10 MB per-file limit.",
                reqId,
                Map.of("max_bytes", 10485760L)
            ));
    }

    @ExceptionHandler({
        HttpMessageNotReadableException.class,
        HttpMediaTypeNotSupportedException.class,
        MissingServletRequestParameterException.class,
        MissingServletRequestPartException.class,
        MethodArgumentTypeMismatchException.class,
        HttpRequestMethodNotSupportedException.class,
        NoResourceFoundException.class,
        NoHandlerFoundException.class,
        IllegalArgumentException.class
    })
    public ResponseEntity<V1ErrorEnvelope> handleInvalidRequest(Exception ex, HttpServletRequest request) {
        String reqId = V1HeadersFilter.getRequestId(request);
        return ResponseEntity.status(V1ErrorCode.REQUEST_INVALID.getStatus())
            .body(new V1ErrorEnvelope(
                V1ErrorCode.REQUEST_INVALID.name(),
                "Request is malformed or contains invalid parameters.",
                reqId,
                Map.of("reason", ex.getClass().getSimpleName())
            ));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<V1ErrorEnvelope> handleUnexpected(Exception ex, HttpServletRequest request) {
        String reqId = V1HeadersFilter.getRequestId(request);
        log.error("v1 unexpected error request_id={}", reqId, ex);
        return ResponseEntity.status(V1ErrorCode.INTERNAL.getStatus())
            .body(new V1ErrorEnvelope(
                V1ErrorCode.INTERNAL.name(),
                "An unexpected internal error occurred.",
                reqId,
                null
            ));
    }
}

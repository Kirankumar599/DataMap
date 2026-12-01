package com.datamap.exception;

import com.datamap.dto.ErrorResponseDto;
import com.datamap.enums.ErrorCode;
import com.datamap.v1.exception.V1ErrorCode;
import com.datamap.v1.exception.V1ErrorEnvelope;
import com.datamap.v1.filter.V1HeadersFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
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
 * Global exception handler ensuring all errors produce uniform JSON responses
 * and never leak raw sensitive data in error messages or logs.
 * Delegates /api/v1/** framework-level exceptions to the Contract v1.0 Section 8 envelope.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(DataMapException.class)
    public ResponseEntity<ErrorResponseDto> handleDataMapException(DataMapException ex) {
        log.warn("Handled application error: [{}]: {}", ex.getErrorCode(), ex.getMessage());
        ErrorResponseDto errorDto = new ErrorResponseDto(
            ex.getErrorCode().name(),
            ex.getMessage()
        );
        return ResponseEntity.status(ex.getStatus()).body(errorDto);
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<?> handleMaxSizeException(MaxUploadSizeExceededException ex, HttpServletRequest request) {
        log.warn("File upload size exceeded limit");
        if (isV1(request)) {
            return ResponseEntity.status(V1ErrorCode.FILE_TOO_LARGE.getStatus())
                .body(new V1ErrorEnvelope(
                    V1ErrorCode.FILE_TOO_LARGE.name(),
                    "Uploaded file exceeds the 10 MB per-file limit.",
                    V1HeadersFilter.getRequestId(request),
                    Map.of("max_bytes", 10485760L)
                ));
        }
        ErrorResponseDto errorDto = new ErrorResponseDto(
            ErrorCode.FILE_TOO_LARGE.name(),
            "File exceeds the 10 MB limit."
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorDto);
    }

    @ExceptionHandler({
        NoResourceFoundException.class,
        NoHandlerFoundException.class,
        HttpRequestMethodNotSupportedException.class,
        HttpMediaTypeNotSupportedException.class,
        HttpMessageNotReadableException.class,
        MissingServletRequestParameterException.class,
        MissingServletRequestPartException.class,
        MethodArgumentTypeMismatchException.class
    })
    public ResponseEntity<?> handleFrameworkRequestError(Exception ex, HttpServletRequest request) {
        if (isV1(request)) {
            return ResponseEntity.status(V1ErrorCode.REQUEST_INVALID.getStatus())
                .body(new V1ErrorEnvelope(
                    V1ErrorCode.REQUEST_INVALID.name(),
                    "Request is malformed, unsupported, or targets an unknown endpoint.",
                    V1HeadersFilter.getRequestId(request),
                    Map.of("reason", ex.getClass().getSimpleName())
                ));
        }
        ErrorResponseDto errorDto = new ErrorResponseDto(
            ErrorCode.INTERNAL_ERROR.name(),
            "Request could not be processed."
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorDto);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> handleIllegalArgument(IllegalArgumentException ex, HttpServletRequest request) {
        log.warn("Invalid argument: {}", ex.getMessage());
        if (isV1(request)) {
            return ResponseEntity.status(V1ErrorCode.REQUEST_INVALID.getStatus())
                .body(new V1ErrorEnvelope(
                    V1ErrorCode.REQUEST_INVALID.name(),
                    "Request contains invalid parameters.",
                    V1HeadersFilter.getRequestId(request),
                    Map.of("reason", "IllegalArgumentException")
                ));
        }
        ErrorResponseDto errorDto = new ErrorResponseDto(
            ErrorCode.PARSE_FAILED.name(),
            ex.getMessage()
        );
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(errorDto);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<?> handleGeneralException(Exception ex, HttpServletRequest request) {
        log.error("Internal unhandled error occurred", ex);
        if (isV1(request)) {
            return ResponseEntity.status(V1ErrorCode.INTERNAL.getStatus())
                .body(new V1ErrorEnvelope(
                    V1ErrorCode.INTERNAL.name(),
                    "An unexpected internal error occurred.",
                    V1HeadersFilter.getRequestId(request),
                    null
                ));
        }
        ErrorResponseDto errorDto = new ErrorResponseDto(
            ErrorCode.INTERNAL_ERROR.name(),
            "An unexpected internal error occurred."
        );
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(errorDto);
    }

    private boolean isV1(HttpServletRequest request) {
        return request != null && request.getRequestURI() != null && request.getRequestURI().startsWith("/api/v1");
    }
}

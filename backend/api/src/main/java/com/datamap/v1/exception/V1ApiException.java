package com.datamap.v1.exception;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Runtime exception for all /api/v1 endpoints carrying structured error code and non-sensitive details.
 */
public class V1ApiException extends RuntimeException {

    private final V1ErrorCode code;
    private final Map<String, Object> details;

    public V1ApiException(V1ErrorCode code, String message) {
        this(code, message, null);
    }

    public V1ApiException(V1ErrorCode code, String message, Map<String, Object> details) {
        super(message);
        this.code = code;
        this.details = details == null ? null : Collections.unmodifiableMap(new LinkedHashMap<>(details));
    }

    public V1ErrorCode getCode() {
        return code;
    }

    public Map<String, Object> getDetails() {
        return details;
    }
}

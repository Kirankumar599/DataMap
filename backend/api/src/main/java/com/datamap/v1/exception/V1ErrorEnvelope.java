package com.datamap.v1.exception;

import com.fasterxml.jackson.annotation.JsonInclude;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

import java.util.Map;

/**
 * Uniform error response envelope per API Contract v1.0 Section 3.7.
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.ALWAYS)
public record V1ErrorEnvelope(
    String code,
    String message,
    String requestId,
    Map<String, Object> details
) {}

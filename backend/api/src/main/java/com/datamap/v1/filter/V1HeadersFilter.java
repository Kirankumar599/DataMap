package com.datamap.v1.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * Sets required X-Request-Id and Cache-Control: no-store headers on all /api/v1 responses.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class V1HeadersFilter extends OncePerRequestFilter {

    public static final String ATTR_REQUEST_ID = "datamap.v1.requestId";

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri == null || !uri.startsWith("/api/v1");
    }

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        String incoming = request.getHeader("X-Request-Id");
        String requestId = (incoming != null && !incoming.isBlank() && incoming.length() <= 64)
            ? incoming.trim()
            : "req_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);

        request.setAttribute(ATTR_REQUEST_ID, requestId);
        response.setHeader("X-Request-Id", requestId);
        response.setHeader("Cache-Control", "no-store");
        filterChain.doFilter(request, response);
    }

    public static String getRequestId(HttpServletRequest request) {
        if (request == null) {
            return "req_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        }
        Object attr = request.getAttribute(ATTR_REQUEST_ID);
        if (attr instanceof String s && !s.isBlank()) {
            return s;
        }
        String fallback = "req_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        request.setAttribute(ATTR_REQUEST_ID, fallback);
        return fallback;
    }
}

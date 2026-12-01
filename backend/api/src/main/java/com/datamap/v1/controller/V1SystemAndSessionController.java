package com.datamap.v1.controller;

import com.datamap.v1.config.V1RuleConfig;
import com.datamap.v1.dto.V1Dtos;
import com.datamap.v1.persistence.MetadataRepository;
import com.datamap.v1.storage.SessionData;
import com.datamap.v1.storage.SessionState;
import com.datamap.v1.storage.SessionStore;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;

/**
 * System (/health, /config) and Session (/sessions/*) endpoints for API Contract v1.0.
 */
@RestController
@RequestMapping("/api/v1")
public class V1SystemAndSessionController {

    private final V1RuleConfig ruleConfig;
    private final SessionStore sessionStore;
    private final MetadataRepository metadataRepository;

    public V1SystemAndSessionController(
        V1RuleConfig ruleConfig,
        SessionStore sessionStore,
        MetadataRepository metadataRepository
    ) {
        this.ruleConfig = ruleConfig;
        this.sessionStore = sessionStore;
        this.metadataRepository = metadataRepository;
    }

    @GetMapping("/health")
    public ResponseEntity<V1Dtos.HealthResponse> health() {
        return ResponseEntity.ok(new V1Dtos.HealthResponse(
            "UP",
            "1.0.0",
            ruleConfig.getRulesetVersion(),
            metadataRepository.getPersistenceStatus()
        ));
    }

    @GetMapping("/config")
    public ResponseEntity<V1Dtos.ConfigResponse> config() {
        return ResponseEntity.ok(new V1Dtos.ConfigResponse(
            ruleConfig.getLimits(),
            ruleConfig.getRecipientTypes(),
            ruleConfig.getPresets(),
            ruleConfig.isShowQuasiIdentifierValues(),
            new V1Dtos.PersistenceConfig(
                metadataRepository.isEnabled(),
                List.of("column_headers", "findings", "metrics", "release_receipts"),
                List.of("cell_values")
            )
        ));
    }

    @PostMapping("/sessions")
    public ResponseEntity<V1Dtos.SessionCreatedResponse> createSession() {
        SessionData session = sessionStore.createSession();
        String expiresIso = session.getExpiresAt().toString();
        V1Dtos.SessionCreatedResponse body = new V1Dtos.SessionCreatedResponse(
            session.getSessionId(),
            session.getState().name(),
            session.getCreatedAt().toString(),
            expiresIso
        );
        return ResponseEntity.created(URI.create("/api/v1/sessions/" + session.getSessionId()))
            .header("X-Session-Expires-At", expiresIso)
            .body(body);
    }

    @GetMapping("/sessions/{sid}")
    public ResponseEntity<V1Dtos.SessionSnapshotResponse> getSession(@PathVariable("sid") String sid) {
        return sessionStore.withSessionRead(sid, session -> {
            V1Dtos.SessionProgress progress = new V1Dtos.SessionProgress(
                session.getState().isAtLeast(SessionState.SCANNED),
                session.getState().isAtLeast(SessionState.LINKED),
                session.getState().isAtLeast(SessionState.PURPOSE_SET),
                session.getExports().size()
            );
            V1Dtos.SessionSnapshotResponse body = new V1Dtos.SessionSnapshotResponse(
                session.getSessionId(),
                session.getState().name(),
                session.getCreatedAt().toString(),
                session.getExpiresAt().toString(),
                session.computeNextStep().name(),
                session.toFileSummaries(),
                progress
            );
            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(body);
        });
    }

    @DeleteMapping("/sessions/{sid}")
    public ResponseEntity<Void> deleteSession(@PathVariable("sid") String sid) {
        sessionStore.deleteSession(sid);
        return ResponseEntity.status(HttpStatus.NO_CONTENT)
            .header(HttpHeaders.CACHE_CONTROL, "no-store")
            .build();
    }
}

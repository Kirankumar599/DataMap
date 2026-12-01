package com.datamap.v1.controller;

import com.datamap.v1.dto.V1Dtos;
import com.datamap.v1.exception.V1ApiException;
import com.datamap.v1.exception.V1ErrorCode;
import com.datamap.v1.persistence.MetadataRepository;
import com.datamap.v1.service.V1ReleaseService;
import com.datamap.v1.storage.SessionData;
import com.datamap.v1.storage.SessionState;
import com.datamap.v1.storage.SessionStore;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Stages 5 & 6 endpoints: /purpose, /exports, /download, /receipt, /preview, and /receipts/{release_id}.
 */
@RestController
@RequestMapping("/api/v1")
public class V1PurposeAndExportController {

    private final SessionStore sessionStore;
    private final V1ReleaseService releaseService;
    private final MetadataRepository metadataRepository;

    public V1PurposeAndExportController(
        SessionStore sessionStore,
        V1ReleaseService releaseService,
        MetadataRepository metadataRepository
    ) {
        this.sessionStore = sessionStore;
        this.releaseService = releaseService;
        this.metadataRepository = metadataRepository;
    }

    @PutMapping("/sessions/{sid}/purpose")
    public ResponseEntity<V1Dtos.PurposeResponse> putPurpose(
        @PathVariable("sid") String sid,
        @RequestBody(required = false) V1Dtos.PurposeRequest request
    ) {
        return sessionStore.withSession(sid, session -> {
            requireState(session, SessionState.LINKED);
            V1Dtos.PurposeResponse resp = releaseService.setPurpose(session, request);
            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(resp);
        });
    }

    @GetMapping("/sessions/{sid}/purpose")
    public ResponseEntity<V1Dtos.PurposeResponse> getPurpose(@PathVariable("sid") String sid) {
        return sessionStore.withSessionRead(sid, session -> {
            requireState(session, SessionState.PURPOSE_SET);
            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(session.getPurposeResponse());
        });
    }

    @PostMapping("/sessions/{sid}/exports")
    public ResponseEntity<V1Dtos.ExportResultResponse> createExport(
        @PathVariable("sid") String sid,
        @RequestBody(required = false) V1Dtos.ExportRequest request
    ) {
        return sessionStore.withSession(sid, session -> {
            requireState(session, SessionState.PURPOSE_SET);
            V1Dtos.ExportResultResponse res = releaseService.exportAndVerify(session, request);
            URI location = URI.create("/api/v1/sessions/" + sid + "/exports/" + res.exportId());
            return ResponseEntity.created(location)
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(res);
        });
    }

    @GetMapping("/sessions/{sid}/exports")
    public ResponseEntity<V1Dtos.ExportListResponse> listExports(@PathVariable("sid") String sid) {
        return sessionStore.withSessionRead(sid, session -> {
            requireState(session, SessionState.APPLIED);
            List<V1Dtos.ExportResultResponse> list = new ArrayList<>();
            for (SessionData.StoredExport exp : session.getExports().values()) {
                list.add(exp.getResult());
            }
            Collections.reverse(list);
            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(new V1Dtos.ExportListResponse(list));
        });
    }

    @GetMapping("/sessions/{sid}/exports/{eid}")
    public ResponseEntity<V1Dtos.ExportResultResponse> getExport(
        @PathVariable("sid") String sid,
        @PathVariable("eid") String eid
    ) {
        return sessionStore.withSessionRead(sid, session -> {
            requireState(session, SessionState.APPLIED);
            SessionData.StoredExport exp = findExportOrThrow(session, eid);
            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(exp.getResult());
        });
    }

    @GetMapping("/sessions/{sid}/exports/{eid}/download")
    public ResponseEntity<byte[]> downloadExport(
        @PathVariable("sid") String sid,
        @PathVariable("eid") String eid
    ) {
        return sessionStore.withSessionRead(sid, session -> {
            requireState(session, SessionState.APPLIED);
            SessionData.StoredExport exp = findExportOrThrow(session, eid);
            return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv; charset=utf-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + exp.getResult().filename() + "\"")
                .header("X-Content-SHA256", exp.getResult().sha256())
                .header("X-DataMap-Verdict", exp.getResult().verdict())
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(exp.getCsvBytes());
        });
    }

    @GetMapping("/sessions/{sid}/exports/{eid}/receipt")
    public ResponseEntity<?> getSessionReceipt(
        @PathVariable("sid") String sid,
        @PathVariable("eid") String eid,
        @RequestParam(value = "format", required = false, defaultValue = "json") String format
    ) {
        validateReceiptFormat(format);
        return sessionStore.withSessionRead(sid, session -> {
            requireState(session, SessionState.APPLIED);
            SessionData.StoredExport exp = findExportOrThrow(session, eid);
            if ("html".equals(format)) {
                return ResponseEntity.ok()
                    .contentType(MediaType.parseMediaType("text/html; charset=utf-8"))
                    .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'")
                    .header("X-Session-Expires-At", session.getExpiresAt().toString())
                    .body(exp.getReceiptHtml());
            }
            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(exp.getReceipt());
        });
    }

    @GetMapping("/receipts/{release_id}")
    public ResponseEntity<?> getPersistedReceipt(
        @PathVariable("release_id") String releaseId,
        @RequestParam(value = "format", required = false, defaultValue = "json") String format
    ) {
        validateReceiptFormat(format);
        MetadataRepository.StoredPersistedReceipt stored = metadataRepository.findReceipt(releaseId)
            .orElseThrow(() -> new V1ApiException(
                V1ErrorCode.EXPORT_NOT_FOUND,
                "Receipt not found or persistence is disabled: " + releaseId,
                Map.of("export_id", releaseId)
            ));
        if ("html".equals(format)) {
            return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/html; charset=utf-8"))
                .header("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'")
                .body(stored.html());
        }
        return ResponseEntity.ok(stored.json());
    }

    @GetMapping("/sessions/{sid}/files/{fid}/preview")
    public ResponseEntity<V1Dtos.PreviewResponse> previewFile(
        @PathVariable("sid") String sid,
        @PathVariable("fid") String fid,
        @RequestParam(value = "limit", required = false, defaultValue = "10") Integer limit
    ) {
        int lim = validatePreviewLimit(limit);
        return sessionStore.withSessionRead(sid, session -> {
            requireState(session, SessionState.LINKED);
            SessionData.StoredFile file = session.getFiles().get(fid);
            if (file == null) {
                throw new V1ApiException(
                    V1ErrorCode.FILE_NOT_FOUND,
                    "Unknown file_id: " + fid,
                    Map.of("file_id", fid)
                );
            }
            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(releaseService.previewUploadedFile(session, file, lim));
        });
    }

    @GetMapping("/sessions/{sid}/exports/{eid}/preview")
    public ResponseEntity<V1Dtos.PreviewResponse> previewExport(
        @PathVariable("sid") String sid,
        @PathVariable("eid") String eid,
        @RequestParam(value = "limit", required = false, defaultValue = "10") Integer limit
    ) {
        int lim = validatePreviewLimit(limit);
        return sessionStore.withSessionRead(sid, session -> {
            requireState(session, SessionState.APPLIED);
            SessionData.StoredExport exp = findExportOrThrow(session, eid);
            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(releaseService.previewExport(exp, lim));
        });
    }

    private SessionData.StoredExport findExportOrThrow(SessionData session, String eid) {
        SessionData.StoredExport exp = session.getExports().get(eid);
        if (exp == null) {
            throw new V1ApiException(
                V1ErrorCode.EXPORT_NOT_FOUND,
                "Unknown export_id: " + eid,
                Map.of("export_id", eid)
            );
        }
        return exp;
    }

    private void validateReceiptFormat(String format) {
        if (!"json".equals(format) && !"html".equals(format)) {
            throw new V1ApiException(
                V1ErrorCode.REQUEST_INVALID,
                "Receipt format must be 'json' or 'html'.",
                Map.of("field", "format", "reason", "INVALID_FORMAT")
            );
        }
    }

    private int validatePreviewLimit(Integer limit) {
        if (limit == null || limit < 1 || limit > 20) {
            throw new V1ApiException(
                V1ErrorCode.REQUEST_INVALID,
                "Preview limit must be between 1 and 20.",
                Map.of("field", "limit", "reason", "OUT_OF_RANGE")
            );
        }
        return limit;
    }

    private void requireState(SessionData session, SessionState required) {
        if (!session.getState().isAtLeast(required)) {
            throw new V1ApiException(
                V1ErrorCode.STATE_CONFLICT,
                "Step requires state " + required + " but current state is " + session.getState() + ".",
                Map.of("required_state", required.name(), "current_state", session.getState().name())
            );
        }
    }
}

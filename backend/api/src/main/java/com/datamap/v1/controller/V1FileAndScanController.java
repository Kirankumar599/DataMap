package com.datamap.v1.controller;

import com.datamap.engine.v1.V1DetectionEngine;
import com.datamap.v1.config.V1RuleConfig;
import com.datamap.v1.dto.V1Dtos;
import com.datamap.v1.exception.V1ApiException;
import com.datamap.v1.exception.V1ErrorCode;
import com.datamap.v1.service.V1FileParser;
import com.datamap.v1.storage.SessionData;
import com.datamap.v1.storage.SessionState;
import com.datamap.v1.storage.SessionStore;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Multi-file upload (/files) and Stage 2 detection (/scan) endpoints per API Contract v1.0.
 */
@RestController
@RequestMapping("/api/v1/sessions/{sid}")
public class V1FileAndScanController {

    private final SessionStore sessionStore;
    private final V1FileParser fileParser;
    private final V1RuleConfig ruleConfig;
    private final V1DetectionEngine detectionEngine = new V1DetectionEngine();

    public V1FileAndScanController(
        SessionStore sessionStore,
        V1FileParser fileParser,
        V1RuleConfig ruleConfig
    ) {
        this.sessionStore = sessionStore;
        this.fileParser = fileParser;
        this.ruleConfig = ruleConfig;
    }

    @PostMapping(value = "/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<V1Dtos.FilesStateResponse> uploadFiles(
        @PathVariable("sid") String sid,
        @RequestPart(value = "files", required = false) List<MultipartFile> files
    ) {
        if (files == null || files.isEmpty()) {
            throw new V1ApiException(
                V1ErrorCode.REQUEST_INVALID,
                "At least one file part named 'files' is required.",
                Map.of("field", "files", "reason", "MISSING")
            );
        }

        return sessionStore.withSession(sid, session -> {
            int maxFiles = ruleConfig.getLimits().maxFiles();
            if (session.getFiles().size() + files.size() > maxFiles) {
                throw new V1ApiException(
                    V1ErrorCode.TOO_MANY_FILES,
                    "A session supports at most " + maxFiles + " files.",
                    Map.of("max_files", maxFiles)
                );
            }

            // All-or-nothing: parse every part before mutating session state
            List<SessionData.StoredFile> parsedBatch = new ArrayList<>(files.size());
            int seqOffset = session.getFiles().size();
            for (int i = 0; i < files.size(); i++) {
                String candidateId = "f" + (seqOffset + i + 1);
                parsedBatch.add(fileParser.parsePart(candidateId, files.get(i)));
            }

            boolean downstreamCleared = false;
            if (session.getState().isAtLeast(SessionState.SCANNED)) {
                session.clearDownstream();
                downstreamCleared = true;
            }

            for (SessionData.StoredFile sf : parsedBatch) {
                String allocatedId = session.allocateFileId();
                SessionData.StoredFile stored = new SessionData.StoredFile(
                    allocatedId,
                    sf.getName(),
                    sf.getType(),
                    sf.getSizeBytes(),
                    sf.getSha256(),
                    sf.getRawBytes(),
                    sf.getHeaders(),
                    sf.getOriginalNames(),
                    sf.getRows(),
                    sf.getRowRefs(),
                    sf.getWarnings()
                );
                session.getFiles().put(allocatedId, stored);
            }
            session.setState(SessionState.UPLOADED);

            return ResponseEntity.status(HttpStatus.CREATED)
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(new V1Dtos.FilesStateResponse(
                    session.getState().name(),
                    downstreamCleared,
                    session.toFileSummaries()
                ));
        });
    }

    @GetMapping("/files")
    public ResponseEntity<V1Dtos.FileListResponse> listFiles(@PathVariable("sid") String sid) {
        return sessionStore.withSessionRead(sid, session -> {
            if (!session.getState().isAtLeast(SessionState.CREATED)) {
                throw new V1ApiException(V1ErrorCode.SESSION_GONE, "Session has expired.");
            }
            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(new V1Dtos.FileListResponse(session.toFileSummaries()));
        });
    }

    @GetMapping("/files/{fid}")
    public ResponseEntity<V1Dtos.FileSummary> getFile(
        @PathVariable("sid") String sid,
        @PathVariable("fid") String fid
    ) {
        return sessionStore.withSessionRead(sid, session -> {
            requireState(session, SessionState.UPLOADED);
            SessionData.StoredFile file = session.getFiles().get(fid);
            if (file == null) {
                throw new V1ApiException(
                    V1ErrorCode.FILE_NOT_FOUND,
                    "Unknown file id: " + fid,
                    Map.of("file_id", fid)
                );
            }
            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(file.toSummary());
        });
    }

    @DeleteMapping("/files/{fid}")
    public ResponseEntity<V1Dtos.FilesStateResponse> deleteFile(
        @PathVariable("sid") String sid,
        @PathVariable("fid") String fid
    ) {
        return sessionStore.withSession(sid, session -> {
            requireState(session, SessionState.UPLOADED);
            SessionData.StoredFile removed = session.getFiles().remove(fid);
            if (removed == null) {
                throw new V1ApiException(
                    V1ErrorCode.FILE_NOT_FOUND,
                    "Unknown file id: " + fid,
                    Map.of("file_id", fid)
                );
            }
            removed.purge();

            boolean downstreamCleared = false;
            if (session.getState().isAtLeast(SessionState.SCANNED)) {
                session.clearDownstream();
                downstreamCleared = true;
            }
            session.setState(session.getFiles().isEmpty() ? SessionState.CREATED : SessionState.UPLOADED);

            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(new V1Dtos.FilesStateResponse(
                    session.getState().name(),
                    downstreamCleared,
                    session.toFileSummaries()
                ));
        });
    }

    @PostMapping("/scan")
    public ResponseEntity<V1Dtos.ScanResultResponse> runScan(@PathVariable("sid") String sid) {
        return sessionStore.withSession(sid, session -> {
            requireState(session, SessionState.UPLOADED);
            if (session.getScanResult() != null && session.getState().isAtLeast(SessionState.SCANNED)) {
                return ResponseEntity.ok()
                    .header("X-Session-Expires-At", session.getExpiresAt().toString())
                    .body(session.getScanResult());
            }

            long t0 = System.currentTimeMillis();
            List<V1DetectionEngine.TableInput> inputs = session.getFiles().values().stream()
                .map(f -> new V1DetectionEngine.TableInput(f.getFileId(), f.getHeaders(), f.getRows()))
                .toList();

            V1DetectionEngine.ScanOutput out = detectionEngine.scanAll(inputs);
            long durationMs = System.currentTimeMillis() - t0;

            List<V1Dtos.ScanFindingItem> dtoFindings = out.findings().stream()
                .map(f -> new V1Dtos.ScanFindingItem(
                    f.fileId(),
                    f.column(),
                    f.ordinal(),
                    f.flagged(),
                    f.label(),
                    f.confidence(),
                    f.reasons(),
                    f.explanation(),
                    f.clues().stream().map(c -> new V1Dtos.ClueItem(c.type(), c.reveals(), c.detail())).toList(),
                    f.hitCounts(),
                    f.maskedSample()
                ))
                .toList();

            session.setState(SessionState.SCANNED);
            V1Dtos.ScanResultResponse response = new V1Dtos.ScanResultResponse(
                SessionState.SCANNED.name(),
                Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(),
                ruleConfig.getRulesetVersion(),
                durationMs,
                new V1Dtos.ScanSummary(
                    session.getFiles().size(),
                    out.columnsScanned(),
                    out.identifierColumns(),
                    out.lowConfidenceColumns(),
                    out.hiddenClues()
                ),
                dtoFindings
            );
            session.setScanResult(response);

            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(response);
        });
    }

    @GetMapping("/scan")
    public ResponseEntity<V1Dtos.ScanResultResponse> getScan(@PathVariable("sid") String sid) {
        return sessionStore.withSessionRead(sid, session -> {
            requireState(session, SessionState.SCANNED);
            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(session.getScanResult());
        });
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

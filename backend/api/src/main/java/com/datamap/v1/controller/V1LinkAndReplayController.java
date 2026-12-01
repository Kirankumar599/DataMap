package com.datamap.v1.controller;

import com.datamap.engine.v1.V1DetectionEngine;
import com.datamap.engine.v1.V1LinkageAndRiskEngine;
import com.datamap.engine.v1.V1ReplayEngine;
import com.datamap.v1.config.V1RuleConfig;
import com.datamap.v1.dto.V1Dtos;
import com.datamap.v1.exception.V1ApiException;
import com.datamap.v1.exception.V1ErrorCode;
import com.datamap.v1.storage.SessionData;
import com.datamap.v1.storage.SessionState;
import com.datamap.v1.storage.SessionStore;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Stages 3 & 4 endpoints: /link, /risk/rows, and /replay per API Contract v1.0 Sections 6.5 & 6.6.
 */
@RestController
@RequestMapping("/api/v1/sessions/{sid}")
public class V1LinkAndReplayController {

    private final SessionStore sessionStore;
    private final V1RuleConfig ruleConfig;
    private final V1LinkageAndRiskEngine linkageAndRiskEngine = new V1LinkageAndRiskEngine();
    private final V1ReplayEngine replayEngine = new V1ReplayEngine();

    public V1LinkAndReplayController(SessionStore sessionStore, V1RuleConfig ruleConfig) {
        this.sessionStore = sessionStore;
        this.ruleConfig = ruleConfig;
    }

    @PostMapping("/link")
    public ResponseEntity<V1Dtos.LinkResultResponse> runLink(@PathVariable("sid") String sid) {
        return sessionStore.withSession(sid, session -> {
            requireState(session, SessionState.SCANNED);
            if (session.getLinkResult() != null && session.getState().isAtLeast(SessionState.LINKED)) {
                return ResponseEntity.ok()
                    .header("X-Session-Expires-At", session.getExpiresAt().toString())
                    .body(session.getLinkResult());
            }

            List<V1LinkageAndRiskEngine.TableSpec> tables = toTableSpecs(session);
            List<V1DetectionEngine.Finding> findings = toEngineFindings(session.getScanResult());

            V1LinkageAndRiskEngine.LinkAndRiskOutput out = linkageAndRiskEngine.analyze(
                tables,
                findings,
                new LinkedHashSet<>(ruleConfig.getQuasiIdentifierHints()),
                new LinkedHashSet<>(ruleConfig.getNonQuasiIdentifierTraps()),
                ruleConfig.getSmallGroupLimit(),
                ruleConfig.isShowQuasiIdentifierValues()
            );

            List<V1Dtos.JoinKeyItem> joinKeysDto = out.joinKeys().stream()
                .map(jk -> new V1Dtos.JoinKeyItem(
                    jk.joinKeyId(),
                    jk.fileA(), jk.colA(), jk.fileB(), jk.colB(),
                    jk.coverageAInB(), jk.coverageBInA(),
                    new V1Dtos.JoinKeyCounts(jk.aValues(), jk.aInB(), jk.bValues(), jk.bInA()),
                    jk.method(), jk.qualifyingDirection(), jk.needsReview(), jk.reviewReasons()
                ))
                .toList();

            List<V1Dtos.QuasiIdentifierSet> qiDto = out.quasiIdentifierSets().stream()
                .map(q -> new V1Dtos.QuasiIdentifierSet(q.fileId(), q.columns()))
                .toList();

            List<V1Dtos.RiskScopeResult> riskDto = out.riskResults().stream()
                .map(r -> new V1Dtos.RiskScopeResult(
                    r.scope(),
                    r.fileId(),
                    r.qiColumns(),
                    r.rowCount(),
                    r.groupCount(),
                    r.uniqueRows(),
                    r.uniqueRatio(),
                    r.k(),
                    r.smallGroups().stream()
                        .map(sg -> new V1Dtos.SmallGroupItem(sg.values(), sg.size()))
                        .toList()
                ))
                .toList();

            session.setState(SessionState.LINKED);
            V1Dtos.LinkResultResponse response = new V1Dtos.LinkResultResponse(
                SessionState.LINKED.name(),
                Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(),
                out.baseFileId(),
                joinKeysDto,
                qiDto,
                new V1Dtos.RiskSection(ruleConfig.getSmallGroupLimit(), riskDto)
            );
            session.setLinkResult(response);

            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(response);
        });
    }

    @GetMapping("/link")
    public ResponseEntity<V1Dtos.LinkResultResponse> getLink(@PathVariable("sid") String sid) {
        return sessionStore.withSessionRead(sid, session -> {
            requireState(session, SessionState.LINKED);
            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(session.getLinkResult());
        });
    }

    @GetMapping("/risk/rows")
    public ResponseEntity<V1Dtos.RiskRowsResponse> getRiskRows(
        @PathVariable("sid") String sid,
        @RequestParam(value = "file_id", required = false) String fileId,
        @RequestParam(value = "limit", required = false, defaultValue = "20") Integer limit
    ) {
        if (fileId == null || fileId.isBlank()) {
            throw new V1ApiException(
                V1ErrorCode.REQUEST_INVALID,
                "Query parameter 'file_id' is required.",
                Map.of("field", "file_id", "reason", "MISSING")
            );
        }
        if (limit == null || limit < 1 || limit > 100) {
            throw new V1ApiException(
                V1ErrorCode.REQUEST_INVALID,
                "Query parameter 'limit' must be between 1 and 100.",
                Map.of("field", "limit", "reason", "OUT_OF_RANGE")
            );
        }

        return sessionStore.withSessionRead(sid, session -> {
            requireState(session, SessionState.LINKED);
            SessionData.StoredFile file = session.getFiles().get(fileId);
            if (file == null) {
                throw new V1ApiException(
                    V1ErrorCode.FILE_NOT_FOUND,
                    "Unknown file_id: " + fileId,
                    Map.of("file_id", fileId)
                );
            }

            List<String> qis = session.getLinkResult().quasiIdentifierSets().stream()
                .filter(q -> q.fileId().equals(fileId))
                .findFirst()
                .map(V1Dtos.QuasiIdentifierSet::columns)
                .orElse(List.of());

            V1LinkageAndRiskEngine.TableSpec spec = new V1LinkageAndRiskEngine.TableSpec(
                file.getFileId(), file.getHeaders(), file.getRows(), file.getRowRefs()
            );
            V1LinkageAndRiskEngine.RiskRowsResult out = linkageAndRiskEngine.listRiskRows(
                spec, qis, limit, ruleConfig.isShowQuasiIdentifierValues()
            );

            List<V1Dtos.RiskRowItem> rowItems = out.rows().stream()
                .map(r -> new V1Dtos.RiskRowItem(r.rowRef(), r.groupSize(), r.values()))
                .toList();

            return ResponseEntity.ok()
                .header("X-Session-Expires-At", session.getExpiresAt().toString())
                .body(new V1Dtos.RiskRowsResponse(
                    out.fileId(),
                    out.qiColumns(),
                    out.totalUniqueRows(),
                    rowItems
                ));
        });
    }

    @PostMapping("/replay")
    public ResponseEntity<V1Dtos.ReplayResponse> runReplay(
        @PathVariable("sid") String sid,
        @RequestBody(required = false) V1Dtos.ReplayRequest request
    ) {
        if (request == null || request.target() == null
            || request.target().fileId() == null || request.target().fileId().isBlank()
            || request.target().rowRef() == null || request.target().rowRef().isBlank()
            || request.facts() == null || request.facts().isEmpty()
            || request.facts().size() > ruleConfig.getLimits().maxReplayFacts()) {
            throw new V1ApiException(
                V1ErrorCode.REQUEST_INVALID,
                "Replay requires valid target (file_id, row_ref) and 1 to " + ruleConfig.getLimits().maxReplayFacts() + " facts.",
                Map.of("field", "facts", "reason", "INVALID_SHAPE")
            );
        }

        return sessionStore.withSessionRead(sid, session -> {
            requireState(session, SessionState.LINKED);
            if (session.getFiles().size() < 2) {
                throw new V1ApiException(
                    V1ErrorCode.STATE_CONFLICT,
                    "Replay requires at least two uploaded files.",
                    Map.of("reason", "REPLAY_REQUIRES_MULTIPLE_FILES")
                );
            }

            SessionData.StoredFile targetFile = session.getFiles().get(request.target().fileId());
            if (targetFile == null) {
                throw new V1ApiException(
                    V1ErrorCode.FILE_NOT_FOUND,
                    "Unknown file_id: " + request.target().fileId(),
                    Map.of("file_id", request.target().fileId())
                );
            }
            if (!targetFile.getRowRefs().contains(request.target().rowRef())) {
                throw new V1ApiException(
                    V1ErrorCode.ROW_REF_INVALID,
                    "Unknown row_ref: " + request.target().rowRef(),
                    Map.of("row_ref", request.target().rowRef())
                );
            }

            List<V1LinkageAndRiskEngine.TableSpec> tables = toTableSpecs(session);
            List<V1LinkageAndRiskEngine.JoinKey> jks = toEngineJoinKeys(session.getLinkResult());
            Map<String, List<String>> qiMap = new LinkedHashMap<>();
            for (V1Dtos.QuasiIdentifierSet q : session.getLinkResult().quasiIdentifierSets()) {
                qiMap.put(q.fileId(), q.columns());
            }

            try {
                V1ReplayEngine.ReplayOutput out = replayEngine.replay(
                    tables,
                    jks,
                    qiMap,
                    request.target().fileId(),
                    request.target().rowRef(),
                    request.facts(),
                    ruleConfig.isShowQuasiIdentifierValues()
                );

                List<V1Dtos.ReplayStep> steps = out.steps().stream()
                    .map(s -> new V1Dtos.ReplayStep(s.fact(), s.poolSize(), s.label()))
                    .toList();

                return ResponseEntity.ok()
                    .header("X-Session-Expires-At", session.getExpiresAt().toString())
                    .body(new V1Dtos.ReplayResponse(
                        request.target(),
                        out.baseFileId(),
                        steps,
                        out.finalPoolSize(),
                        out.unique(),
                        out.disclaimer()
                    ));
            } catch (V1ReplayEngine.ReplayValidationException ex) {
                throw new V1ApiException(
                    V1ErrorCode.REPLAY_FACT_INVALID,
                    ex.getMessage(),
                    Map.of("fact", ex.getFact(), "reason", ex.getReason())
                );
            }
        });
    }

    private List<V1LinkageAndRiskEngine.TableSpec> toTableSpecs(SessionData session) {
        return session.getFiles().values().stream()
            .map(f -> new V1LinkageAndRiskEngine.TableSpec(
                f.getFileId(), f.getHeaders(), f.getRows(), f.getRowRefs()
            ))
            .toList();
    }

    private List<V1DetectionEngine.Finding> toEngineFindings(V1Dtos.ScanResultResponse scan) {
        return scan.findings().stream()
            .map(f -> new V1DetectionEngine.Finding(
                f.fileId(),
                f.column(),
                f.ordinal(),
                f.flagged(),
                f.label(),
                f.confidence(),
                f.reasons(),
                f.explanation(),
                f.clues().stream().map(c -> new V1DetectionEngine.Clue(c.type(), c.reveals(), c.detail())).toList(),
                f.hitCounts(),
                f.maskedSample()
            ))
            .toList();
    }

    private List<V1LinkageAndRiskEngine.JoinKey> toEngineJoinKeys(V1Dtos.LinkResultResponse link) {
        return link.joinKeys().stream()
            .map(jk -> new V1LinkageAndRiskEngine.JoinKey(
                jk.joinKeyId(),
                jk.fileA(), jk.colA(), jk.fileB(), jk.colB(),
                jk.coverageAInB(), jk.coverageBInA(),
                jk.counts().aValues(), jk.counts().aInB(),
                jk.counts().bValues(), jk.counts().bInA(),
                jk.method(), jk.qualifyingDirection(), jk.needsReview(), jk.reviewReasons()
            ))
            .toList();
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

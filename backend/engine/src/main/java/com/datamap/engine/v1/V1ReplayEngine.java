package com.datamap.engine.v1;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pure Java Re-identification Replay engine.
 * Applies quasi-identifier facts sequentially on real rows and returns candidate-pool counts.
 */
public class V1ReplayEngine {

    public static final String REPLAY_DISCLAIMER =
        "A pool of 1 means this record is unique in the supplied data, not that the person is identified in the real world.";

    public static class ReplayValidationException extends RuntimeException {
        private final String fact;
        private final String reason;

        public ReplayValidationException(String fact, String reason, String message) {
            super(message);
            this.fact = fact;
            this.reason = reason;
        }

        public String getFact() { return fact; }
        public String getReason() { return reason; }
    }

    public record Step(String fact, int poolSize, String label) {}

    public record ReplayOutput(
        String targetFileId,
        String rowRef,
        String baseFileId,
        List<Step> steps,
        int finalPoolSize,
        boolean unique,
        String disclaimer
    ) {}

    public ReplayOutput replay(
        List<V1LinkageAndRiskEngine.TableSpec> tables,
        List<V1LinkageAndRiskEngine.JoinKey> joinKeys,
        Map<String, List<String>> qiByFile,
        String targetFileId,
        String targetRowRef,
        List<String> facts,
        boolean showQuasiIdentifierValues
    ) {
        Map<String, V1LinkageAndRiskEngine.TableSpec> tableMap = new LinkedHashMap<>();
        for (V1LinkageAndRiskEngine.TableSpec t : tables) {
            tableMap.put(t.fileId(), t);
        }

        V1LinkageAndRiskEngine.TableSpec targetTable = tableMap.get(targetFileId);
        int targetIdx = targetTable.rowRefs().indexOf(targetRowRef);
        List<String> targetRow = targetTable.rows().get(targetIdx);

        // Pre-index other files into targetFileId via discovered join keys for cross-file facts (f2.scheme)
        Map<String, Map<String, List<String>>> joinLookup = new LinkedHashMap<>();
        Map<String, Integer> targetJoinColIdx = new LinkedHashMap<>();
        for (V1LinkageAndRiskEngine.JoinKey jk : joinKeys) {
            String otherId = null;
            String otherCol = null;
            String targetCol = null;
            if (jk.fileA().equals(targetFileId)) {
                otherId = jk.fileB();
                otherCol = jk.colB();
                targetCol = jk.colA();
            } else if (jk.fileB().equals(targetFileId)) {
                otherId = jk.fileA();
                otherCol = jk.colA();
                targetCol = jk.colB();
            }
            if (otherId != null && !joinLookup.containsKey(otherId)) {
                V1LinkageAndRiskEngine.TableSpec other = tableMap.get(otherId);
                int oIdx = other.headers().indexOf(otherCol);
                int tIdx = targetTable.headers().indexOf(targetCol);
                if (oIdx >= 0 && tIdx >= 0) {
                    Map<String, List<String>> idxMap = new HashMap<>();
                    for (List<String> r : other.rows()) {
                        String k = V1LinkageAndRiskEngine.normalizeValue(oIdx < r.size() ? r.get(oIdx) : null);
                        if (!k.isEmpty()) {
                            idxMap.putIfAbsent(k, r);
                        }
                    }
                    joinLookup.put(otherId, idxMap);
                    targetJoinColIdx.put(otherId, tIdx);
                }
            }
        }

        // Validate facts & resolve accessors
        Set<String> seenFacts = new HashSet<>();
        record FactAccessor(String fact, String targetVal, int localColIdx, String linkedFileId, int linkedColIdx) {}
        List<FactAccessor> accessors = new ArrayList<>(facts.size());

        for (String fact : facts) {
            if (!seenFacts.add(fact)) {
                throw new ReplayValidationException(fact, "DUPLICATE", "Duplicate replay fact: " + fact);
            }
            if (fact.contains(".")) {
                String[] parts = fact.split("\\.", 2);
                String fid = parts[0];
                String col = parts[1];
                V1LinkageAndRiskEngine.TableSpec t = tableMap.get(fid);
                if (t == null || !t.headers().contains(col)) {
                    throw new ReplayValidationException(fact, "UNKNOWN_COLUMN", "Unknown column: " + fact);
                }
                List<String> qis = qiByFile.getOrDefault(fid, List.of());
                if (!qis.contains(col)) {
                    throw new ReplayValidationException(fact, "NOT_QUASI_IDENTIFIER", "Column is not a quasi-identifier: " + fact);
                }
                int colIdx = t.headers().indexOf(col);
                if (fid.equals(targetFileId)) {
                    String tv = colIdx < targetRow.size() ? safe(targetRow.get(colIdx)) : "";
                    accessors.add(new FactAccessor(fact, tv, colIdx, null, -1));
                } else {
                    if (!joinLookup.containsKey(fid)) {
                        throw new ReplayValidationException(fact, "UNKNOWN_COLUMN", "No join path to " + fid);
                    }
                    String tVal = readLinkedValue(targetRow, targetJoinColIdx.get(fid), joinLookup.get(fid), colIdx);
                    accessors.add(new FactAccessor(fact, tVal, -1, fid, colIdx));
                }
            } else {
                if (targetTable.headers().contains(fact)) {
                    List<String> qis = qiByFile.getOrDefault(targetFileId, List.of());
                    if (!qis.contains(fact)) {
                        throw new ReplayValidationException(fact, "NOT_QUASI_IDENTIFIER", "Column is not a quasi-identifier: " + fact);
                    }
                    int colIdx = targetTable.headers().indexOf(fact);
                    String tv = colIdx < targetRow.size() ? safe(targetRow.get(colIdx)) : "";
                    accessors.add(new FactAccessor(fact, tv, colIdx, null, -1));
                } else {
                    // Check if ambiguous across other tables
                    List<String> matches = new ArrayList<>();
                    for (V1LinkageAndRiskEngine.TableSpec t : tables) {
                        if (t.headers().contains(fact)) {
                            matches.add(t.fileId());
                        }
                    }
                    if (matches.size() > 1) {
                        throw new ReplayValidationException(fact, "AMBIGUOUS", "Ambiguous column across files: " + fact);
                    }
                    throw new ReplayValidationException(fact, "UNKNOWN_COLUMN", "Unknown column in target file: " + fact);
                }
            }
        }

        List<Step> steps = new ArrayList<>(accessors.size() + 1);
        List<List<String>> pool = new ArrayList<>(targetTable.rows());
        steps.add(new Step("none", pool.size(), null));

        for (FactAccessor acc : accessors) {
            List<List<String>> nextPool = new ArrayList<>();
            for (List<String> candidate : pool) {
                String val;
                if (acc.linkedFileId() == null) {
                    val = acc.localColIdx() < candidate.size() ? safe(candidate.get(acc.localColIdx())) : "";
                } else {
                    val = readLinkedValue(candidate, targetJoinColIdx.get(acc.linkedFileId()), joinLookup.get(acc.linkedFileId()), acc.linkedColIdx());
                }
                if (acc.targetVal().equals(val)) {
                    nextPool.add(candidate);
                }
            }
            pool = nextPool;
            String label = showQuasiIdentifierValues ? (acc.fact() + " = " + acc.targetVal()) : null;
            steps.add(new Step(acc.fact(), pool.size(), label));
        }

        int finalSize = pool.size();
        return new ReplayOutput(
            targetFileId,
            targetRowRef,
            targetFileId,
            steps,
            finalSize,
            finalSize == 1,
            REPLAY_DISCLAIMER
        );
    }

    private String readLinkedValue(
        List<String> baseRow,
        int baseKeyColIdx,
        Map<String, List<String>> otherIndex,
        int otherValColIdx
    ) {
        String key = V1LinkageAndRiskEngine.normalizeValue(baseKeyColIdx < baseRow.size() ? baseRow.get(baseKeyColIdx) : null);
        List<String> otherRow = otherIndex.get(key);
        if (otherRow == null || otherValColIdx >= otherRow.size()) {
            return "";
        }
        return safe(otherRow.get(otherValColIdx));
    }

    private String safe(String s) {
        return s == null ? "" : s.trim();
    }
}

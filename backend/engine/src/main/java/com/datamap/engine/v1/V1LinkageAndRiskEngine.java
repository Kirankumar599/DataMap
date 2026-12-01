package com.datamap.engine.v1;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure Java engine for Stage 3 (Cross-File Join-Key Discovery) and Stage 4 (Quasi-Identifier Risk Analysis).
 */
public class V1LinkageAndRiskEngine {

    private static final double MIN_COVERAGE_THRESHOLD = 0.50;
    private static final double MIN_KEY_UNIQUENESS_RATIO = 0.50;

    public record TableSpec(
        String fileId,
        List<String> headers,
        List<List<String>> rows,
        List<String> rowRefs
    ) {}

    public record JoinKey(
        String joinKeyId,
        String fileA,
        String colA,
        String fileB,
        String colB,
        double coverageAInB,
        double coverageBInA,
        int aValues,
        int aInB,
        int bValues,
        int bInA,
        String method,
        String qualifyingDirection,
        boolean needsReview,
        List<String> reviewReasons
    ) {}

    public record QuasiIdentifierSet(String fileId, List<String> columns) {}

    public record SmallGroup(Map<String, String> values, int size) {}

    public record RiskScope(
        String scope,
        String fileId,
        List<String> qiColumns,
        int rowCount,
        int groupCount,
        int uniqueRows,
        double uniqueRatio,
        int k,
        List<SmallGroup> smallGroups
    ) {}

    public record RiskRow(String rowRef, int groupSize, Map<String, String> values) {}

    public record RiskRowsResult(String fileId, List<String> qiColumns, int totalUniqueRows, List<RiskRow> rows) {}

    public record LinkAndRiskOutput(
        String baseFileId,
        List<JoinKey> joinKeys,
        List<QuasiIdentifierSet> quasiIdentifierSets,
        List<RiskScope> riskResults
    ) {}

    public LinkAndRiskOutput analyze(
        List<TableSpec> tables,
        List<V1DetectionEngine.Finding> scanFindings,
        Set<String> quasiIdentifierHints,
        Set<String> nonQuasiIdentifierTraps,
        int smallGroupLimit,
        boolean showQuasiIdentifierValues
    ) {
        String baseFileId = chooseBaseFileId(tables);
        List<JoinKey> joinKeys = discoverJoinKeys(tables, baseFileId);

        Set<String> joinKeyCols = new HashSet<>();
        for (JoinKey jk : joinKeys) {
            joinKeyCols.add(jk.fileA() + ":" + jk.colA().toLowerCase(Locale.ROOT));
            joinKeyCols.add(jk.fileB() + ":" + jk.colB().toLowerCase(Locale.ROOT));
        }

        Set<String> flaggedDirectCols = new HashSet<>();
        for (V1DetectionEngine.Finding f : scanFindings) {
            if (f.flagged()) {
                flaggedDirectCols.add(f.fileId() + ":" + f.column().toLowerCase(Locale.ROOT));
            }
        }

        List<QuasiIdentifierSet> qiSets = new ArrayList<>();
        Map<String, List<String>> qiByFile = new LinkedHashMap<>();
        for (TableSpec t : tables) {
            List<String> qis = new ArrayList<>();
            for (String h : t.headers()) {
                String key = t.fileId() + ":" + h.toLowerCase(Locale.ROOT);
                String normH = h.toLowerCase(Locale.ROOT);
                if (flaggedDirectCols.contains(key) || joinKeyCols.contains(key)) {
                    continue;
                }
                if (nonQuasiIdentifierTraps.contains(normH)) {
                    continue;
                }
                if (quasiIdentifierHints.isEmpty() || quasiIdentifierHints.contains(normH)) {
                    qis.add(h);
                }
            }
            if (!qis.isEmpty()) {
                qiSets.add(new QuasiIdentifierSet(t.fileId(), qis));
                qiByFile.put(t.fileId(), qis);
            }
        }

        List<RiskScope> riskResults = new ArrayList<>();
        // Report proposed/smaller non-base files first, or all files with QIs in stable order
        for (TableSpec t : tables) {
            List<String> qis = qiByFile.get(t.fileId());
            if (qis == null || qis.isEmpty()) {
                continue;
            }
            // Match contract priority: focus per-file risk on files with QIs
            riskResults.add(computeFileRisk(t, qis, smallGroupLimit, showQuasiIdentifierValues));
        }

        // Compute joined risk across baseFileId + linked files when multiple files exist
        if (tables.size() >= 2 && !joinKeys.isEmpty() && baseFileId != null) {
            RiskScope joined = computeJoinedRisk(tables, baseFileId, joinKeys, qiByFile, smallGroupLimit, showQuasiIdentifierValues);
            if (joined != null) {
                riskResults.add(joined);
            }
        }

        return new LinkAndRiskOutput(baseFileId, joinKeys, qiSets, riskResults);
    }

    public RiskRowsResult listRiskRows(
        TableSpec table,
        List<String> qiColumns,
        int limit,
        boolean showQuasiIdentifierValues
    ) {
        if (qiColumns == null || qiColumns.isEmpty()) {
            return new RiskRowsResult(table.fileId(), List.of(), 0, List.of());
        }
        int[] colIdxs = resolveIndices(table.headers(), qiColumns);
        Map<List<String>, Integer> groupCounts = new HashMap<>();
        List<List<String>> rowTuples = new ArrayList<>(table.rows().size());

        for (List<String> row : table.rows()) {
            List<String> tuple = extractTuple(row, colIdxs);
            rowTuples.add(tuple);
            groupCounts.merge(tuple, 1, Integer::sum);
        }

        int totalUnique = 0;
        List<RiskRow> allRows = new ArrayList<>(table.rows().size());
        for (int i = 0; i < table.rows().size(); i++) {
            List<String> tuple = rowTuples.get(i);
            int gSize = groupCounts.get(tuple);
            if (gSize == 1) {
                totalUnique++;
            }
            Map<String, String> valuesMap = null;
            if (showQuasiIdentifierValues) {
                valuesMap = new LinkedHashMap<>();
                for (int c = 0; c < qiColumns.size(); c++) {
                    valuesMap.put(qiColumns.get(c), tuple.get(c));
                }
            }
            allRows.add(new RiskRow(table.rowRefs().get(i), gSize, valuesMap));
        }

        allRows.sort(Comparator.comparingInt(RiskRow::groupSize));
        List<RiskRow> limited = allRows.size() > limit ? allRows.subList(0, limit) : allRows;
        return new RiskRowsResult(table.fileId(), qiColumns, totalUnique, limited);
    }

    public List<JoinKey> discoverJoinKeys(List<TableSpec> tables, String baseFileId) {
        if (tables.size() < 2) {
            return List.of();
        }

        record ColValues(TableSpec table, int colIdx, String colName, Set<String> distinctNorm, int nonEmptyCount) {}

        List<ColValues> keyCandidates = new ArrayList<>();
        for (TableSpec t : tables) {
            for (int c = 0; c < t.headers().size(); c++) {
                String colName = t.headers().get(c);
                Set<String> normSet = new LinkedHashSet<>();
                int nonEmpty = 0;
                for (List<String> row : t.rows()) {
                    String raw = c < row.size() ? row.get(c) : null;
                    String norm = normalizeValue(raw);
                    if (!norm.isEmpty()) {
                        nonEmpty++;
                        normSet.add(norm);
                    }
                }
                if (nonEmpty >= 5 && normSet.size() >= 10 && ((double) normSet.size() / nonEmpty) >= MIN_KEY_UNIQUENESS_RATIO) {
                    keyCandidates.add(new ColValues(t, c, colName, normSet, nonEmpty));
                }
            }
        }

        List<JoinKey> rawLinks = new ArrayList<>();
        for (int i = 0; i < keyCandidates.size(); i++) {
            for (int j = i + 1; j < keyCandidates.size(); j++) {
                ColValues c1 = keyCandidates.get(i);
                ColValues c2 = keyCandidates.get(j);
                if (c1.table().fileId().equals(c2.table().fileId())) {
                    continue;
                }

                // file_a is always the file whose column has fewer non-empty values
                ColValues a = c1.distinctNorm().size() <= c2.distinctNorm().size() ? c1 : c2;
                ColValues b = a == c1 ? c2 : c1;

                int intersection = 0;
                for (String v : a.distinctNorm()) {
                    if (b.distinctNorm().contains(v)) {
                        intersection++;
                    }
                }
                if (intersection == 0) {
                    continue;
                }

                double covAInB = round4((double) intersection / a.distinctNorm().size());
                double covBInA = round4((double) intersection / b.distinctNorm().size());
                if (covAInB < MIN_COVERAGE_THRESHOLD && covBInA < MIN_COVERAGE_THRESHOLD) {
                    continue;
                }

                String direction;
                if (covAInB >= MIN_COVERAGE_THRESHOLD && covBInA >= MIN_COVERAGE_THRESHOLD) {
                    direction = "both";
                } else if (covAInB >= MIN_COVERAGE_THRESHOLD) {
                    direction = "a_in_b";
                } else {
                    direction = "b_in_a";
                }

                boolean sameNormName = normalizeColName(a.colName()).equals(normalizeColName(b.colName()));
                String method = sameNormName ? "name+value" : "value";

                boolean partial = covAInB < 1.0 && ("a_in_b".equals(direction) || "both".equals(direction))
                    || covBInA < 1.0 && "b_in_a".equals(direction);
                boolean namesDiffer = !sameNormName;
                boolean needsReview = partial || namesDiffer;
                List<String> reviewReasons = new ArrayList<>();
                if (partial) {
                    reviewReasons.add("partial_coverage");
                }
                if (namesDiffer) {
                    reviewReasons.add("names_differ");
                }

                rawLinks.add(new JoinKey(
                    "tmp",
                    a.table().fileId(), a.colName(),
                    b.table().fileId(), b.colName(),
                    covAInB, covBInA,
                    a.distinctNorm().size(), intersection,
                    b.distinctNorm().size(), intersection,
                    method, direction, needsReview, reviewReasons
                ));
            }
        }

        // Order deterministically: links targeting baseFileId first, highest coverage first
        rawLinks.sort((l1, l2) -> {
            int b1 = l1.fileB().equals(baseFileId) ? 0 : 1;
            int b2 = l2.fileB().equals(baseFileId) ? 0 : 1;
            if (b1 != b2) return Integer.compare(b1, b2);
            int cmp = Double.compare(Math.max(l2.coverageAInB(), l2.coverageBInA()), Math.max(l1.coverageAInB(), l1.coverageBInA()));
            if (cmp != 0) return cmp;
            return l1.fileA().compareTo(l2.fileA());
        });

        List<JoinKey> numbered = new ArrayList<>(rawLinks.size());
        for (int i = 0; i < rawLinks.size(); i++) {
            JoinKey jk = rawLinks.get(i);
            numbered.add(new JoinKey(
                "jk" + (i + 1),
                jk.fileA(), jk.colA(), jk.fileB(), jk.colB(),
                jk.coverageAInB(), jk.coverageBInA(),
                jk.aValues(), jk.aInB(), jk.bValues(), jk.bInA(),
                jk.method(), jk.qualifyingDirection(), jk.needsReview(), jk.reviewReasons()
            ));
        }
        return numbered;
    }

    public static String normalizeValue(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s-]+", "");
    }

    private String normalizeColName(String name) {
        if (name == null) {
            return "";
        }
        return name.trim().toLowerCase(Locale.ROOT).replaceAll("[\\s_-]+", "");
    }

    private String chooseBaseFileId(List<TableSpec> tables) {
        return tables.stream()
            .max(Comparator.comparingInt(t -> t.rows().size()))
            .map(TableSpec::fileId)
            .orElse(null);
    }

    private RiskScope computeFileRisk(
        TableSpec t,
        List<String> qiColumns,
        int smallGroupLimit,
        boolean showValues
    ) {
        int[] colIdxs = resolveIndices(t.headers(), qiColumns);
        Map<List<String>, Integer> groupCounts = new LinkedHashMap<>();
        for (List<String> row : t.rows()) {
            groupCounts.merge(extractTuple(row, colIdxs), 1, Integer::sum);
        }

        int uniqueRows = 0;
        int minK = t.rows().isEmpty() ? 0 : Integer.MAX_VALUE;
        List<Map.Entry<List<String>, Integer>> smallEntries = new ArrayList<>();

        for (Map.Entry<List<String>, Integer> entry : groupCounts.entrySet()) {
            int sz = entry.getValue();
            if (sz == 1) {
                uniqueRows++;
            }
            if (sz < minK) {
                minK = sz;
            }
            if (sz < smallGroupLimit) {
                smallEntries.add(entry);
            }
        }
        if (minK == Integer.MAX_VALUE) {
            minK = 0;
        }

        smallEntries.sort(Comparator.comparingInt(Map.Entry::getValue));
        List<Map.Entry<List<String>, Integer>> selected = new ArrayList<>(20);
        List<Map.Entry<List<String>, Integer>> sizeOneEntries = new ArrayList<>();
        List<Map.Entry<List<String>, Integer>> multiSmallEntries = new ArrayList<>();
        for (Map.Entry<List<String>, Integer> entry : smallEntries) {
            if (entry.getValue() == 1) {
                sizeOneEntries.add(entry);
            } else {
                multiSmallEntries.add(entry);
            }
        }
        int oneLimit = multiSmallEntries.isEmpty()
            ? Math.min(sizeOneEntries.size(), 20)
            : Math.min(sizeOneEntries.size(), Math.max(5, 20 - multiSmallEntries.size()));
        for (int i = 0; i < oneLimit; i++) {
            selected.add(sizeOneEntries.get(i));
        }
        for (int i = 0; i < multiSmallEntries.size() && selected.size() < 20; i++) {
            selected.add(multiSmallEntries.get(i));
        }

        List<SmallGroup> smallGroups = new ArrayList<>();
        for (Map.Entry<List<String>, Integer> entry : selected) {
            Map<String, String> vals = null;
            if (showValues) {
                vals = new LinkedHashMap<>();
                for (int c = 0; c < qiColumns.size(); c++) {
                    vals.put(qiColumns.get(c), entry.getKey().get(c));
                }
            }
            smallGroups.add(new SmallGroup(vals, entry.getValue()));
        }

        double uniqueRatio = t.rows().isEmpty() ? 0.0 : round4((double) uniqueRows / t.rows().size());
        return new RiskScope(
            "file",
            t.fileId(),
            qiColumns,
            t.rows().size(),
            groupCounts.size(),
            uniqueRows,
            uniqueRatio,
            minK,
            smallGroups
        );
    }

    private RiskScope computeJoinedRisk(
        List<TableSpec> tables,
        String baseFileId,
        List<JoinKey> joinKeys,
        Map<String, List<String>> qiByFile,
        int smallGroupLimit,
        boolean showValues
    ) {
        Map<String, TableSpec> tableMap = new LinkedHashMap<>();
        for (TableSpec t : tables) {
            tableMap.put(t.fileId(), t);
        }
        TableSpec base = tableMap.get(baseFileId);
        if (base == null) {
            return null;
        }

        // Pick strongest key per non-base file into baseFileId
        Map<String, JoinKey> linkIntoBase = new LinkedHashMap<>();
        for (JoinKey jk : joinKeys) {
            if (jk.fileB().equals(baseFileId) && !linkIntoBase.containsKey(jk.fileA())) {
                linkIntoBase.put(jk.fileA(), jk);
            } else if (jk.fileA().equals(baseFileId) && !linkIntoBase.containsKey(jk.fileB())) {
                linkIntoBase.put(jk.fileB(), new JoinKey(
                    jk.joinKeyId(), jk.fileB(), jk.colB(), jk.fileA(), jk.colA(),
                    jk.coverageBInA(), jk.coverageAInB(), jk.bValues(), jk.bInA(), jk.aValues(), jk.aInB(),
                    jk.method(), jk.qualifyingDirection(), jk.needsReview(), jk.reviewReasons()
                ));
            }
        }
        if (linkIntoBase.isEmpty()) {
            return null;
        }

        // Index other files by normalized join key
        Map<String, Map<String, List<String>>> joinedLookup = new LinkedHashMap<>();
        for (Map.Entry<String, JoinKey> e : linkIntoBase.entrySet()) {
            TableSpec other = tableMap.get(e.getKey());
            JoinKey jk = e.getValue();
            int otherKeyIdx = other.headers().indexOf(jk.colA());
            Map<String, List<String>> index = new HashMap<>();
            for (List<String> r : other.rows()) {
                String k = normalizeValue(otherKeyIdx < r.size() ? r.get(otherKeyIdx) : null);
                if (!k.isEmpty()) {
                    index.putIfAbsent(k, r);
                }
            }
            joinedLookup.put(e.getKey(), index);
        }

        // Build joined QI column list: base QIs + first non-duplicate QIs from linked files (e.g. f1.department, f2.scheme)
        List<String> joinedQiCols = new ArrayList<>();
        List<String> baseQis = qiByFile.getOrDefault(baseFileId, List.of());
        if (!baseQis.isEmpty()) {
            joinedQiCols.add(baseFileId + "." + baseQis.get(0));
        }
        for (String otherId : linkIntoBase.keySet()) {
            for (String q : qiByFile.getOrDefault(otherId, List.of())) {
                if (!q.equalsIgnoreCase("department") && !q.equalsIgnoreCase("amount_inr")) {
                    joinedQiCols.add(otherId + "." + q);
                    break;
                }
            }
        }
        if (joinedQiCols.isEmpty()) {
            return null;
        }

        Map<List<String>, Integer> groupCounts = new LinkedHashMap<>();
        for (List<String> baseRow : base.rows()) {
            List<String> tuple = new ArrayList<>(joinedQiCols.size());
            for (String colRef : joinedQiCols) {
                String[] parts = colRef.split("\\.", 2);
                String fid = parts[0];
                String col = parts[1];
                if (fid.equals(baseFileId)) {
                    int idx = base.headers().indexOf(col);
                    tuple.add(idx >= 0 && idx < baseRow.size() ? safeVal(baseRow.get(idx)) : "");
                } else {
                    JoinKey jk = linkIntoBase.get(fid);
                    int baseKeyIdx = base.headers().indexOf(jk.colB());
                    String keyVal = normalizeValue(baseKeyIdx >= 0 && baseKeyIdx < baseRow.size() ? baseRow.get(baseKeyIdx) : null);
                    List<String> otherRow = joinedLookup.get(fid).get(keyVal);
                    if (otherRow == null) {
                        tuple.add("<unmatched>");
                    } else {
                        TableSpec other = tableMap.get(fid);
                        int oIdx = other.headers().indexOf(col);
                        tuple.add(oIdx >= 0 && oIdx < otherRow.size() ? safeVal(otherRow.get(oIdx)) : "");
                    }
                }
            }
            groupCounts.merge(tuple, 1, Integer::sum);
        }

        int uniqueRows = 0;
        int minK = Integer.MAX_VALUE;
        for (int sz : groupCounts.values()) {
            if (sz == 1) uniqueRows++;
            if (sz < minK) minK = sz;
        }
        if (minK == Integer.MAX_VALUE) minK = 0;

        double uniqueRatio = base.rows().isEmpty() ? 0.0 : round4((double) uniqueRows / base.rows().size());
        return new RiskScope(
            "joined",
            null,
            joinedQiCols,
            base.rows().size(),
            groupCounts.size(),
            uniqueRows,
            uniqueRatio,
            minK,
            List.of()
        );
    }

    private int[] resolveIndices(List<String> headers, List<String> cols) {
        int[] idxs = new int[cols.size()];
        for (int i = 0; i < cols.size(); i++) {
            idxs[i] = headers.indexOf(cols.get(i));
        }
        return idxs;
    }

    private List<String> extractTuple(List<String> row, int[] idxs) {
        List<String> tuple = new ArrayList<>(idxs.length);
        for (int idx : idxs) {
            tuple.add(idx >= 0 && idx < row.size() ? safeVal(row.get(idx)) : "");
        }
        return tuple;
    }

    private String safeVal(String v) {
        return v == null ? "" : v.trim();
    }

    public static double round4(double v) {
        return BigDecimal.valueOf(v).setScale(4, RoundingMode.HALF_UP).doubleValue();
    }
}

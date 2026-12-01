package com.datamap.engine.v1;

import com.datamap.engine.checksum.VerhoeffChecksum;
import com.datamap.engine.detector.AadhaarDetector;
import com.datamap.engine.detector.EmailDetector;
import com.datamap.engine.detector.PanDetector;
import com.datamap.engine.detector.PhoneDetector;
import com.datamap.engine.enums.IdentifierType;
import com.datamap.engine.header.HeaderMatcher;
import com.datamap.engine.masker.Masker;
import com.datamap.engine.model.DetectionResult;
import com.datamap.engine.model.HeaderMatchResult;
import com.datamap.engine.scoring.Sampler;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure Java v1 detection engine producing one finding per column, including
 * cleared look-alike traps, hidden clues (USN, PAN, scheme), and free-text hit counts.
 */
public class V1DetectionEngine {

    private static final Pattern USN_PATTERN = Pattern.compile("^1[A-Z]{2}\\d{2}[A-Z]{2}\\d{3}$");
    private static final Pattern TWELVE_DIGITS = Pattern.compile("^\\d{12}$");
    private static final Pattern TEN_DIGITS = Pattern.compile("^\\d{10}$");
    private static final Pattern EMBEDDED_PHONE = Pattern.compile("(?<!\\d)[6-9]\\d{9}(?!\\d)");
    private static final Pattern EMBEDDED_EMAIL = Pattern.compile("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    private static final Pattern SOCIAL_CATEGORY_SCHEME = Pattern.compile(
        "\\b(sc|st|obc|sc/st|minority|ebc|bc|post-matric|caste|tribal)\\b",
        Pattern.CASE_INSENSITIVE
    );

    private final AadhaarDetector aadhaarDetector = new AadhaarDetector();
    private final PanDetector panDetector = new PanDetector();
    private final PhoneDetector phoneDetector = new PhoneDetector();
    private final EmailDetector emailDetector = new EmailDetector();
    private final HeaderMatcher headerMatcher = new HeaderMatcher();
    private final Sampler sampler = new Sampler();

    public record Clue(String type, List<String> reveals, String detail) {}

    public record Finding(
        String fileId,
        String column,
        int ordinal,
        boolean flagged,
        String label,
        String confidence,
        List<String> reasons,
        String explanation,
        List<Clue> clues,
        Map<String, Integer> hitCounts,
        String maskedSample
    ) {}

    public record TableInput(String fileId, List<String> headers, List<List<String>> rows) {}

    public record ScanOutput(
        int columnsScanned,
        int identifierColumns,
        int lowConfidenceColumns,
        int hiddenClues,
        List<Finding> findings
    ) {}

    public ScanOutput scanAll(List<TableInput> tables) {
        List<Finding> allFindings = new ArrayList<>();
        int totalColumns = 0;
        int identifierCols = 0;
        int lowConfCols = 0;
        int hiddenClues = 0;

        for (TableInput table : tables) {
            List<String> headers = table.headers();
            List<List<String>> rows = table.rows();
            for (int colIdx = 0; colIdx < headers.size(); colIdx++) {
                totalColumns++;
                String colName = headers.get(colIdx);
                List<String> colValues = extractColumn(rows, colIdx);
                Finding finding = analyzeColumn(table.fileId(), colName, colIdx + 1, colValues);
                allFindings.add(finding);

                if (finding.flagged() && !isLowConfidenceNameOnly(finding)) {
                    identifierCols++;
                }
                if ("low".equals(finding.confidence())) {
                    lowConfCols++;
                }
                hiddenClues += finding.clues().size();
            }
        }

        return new ScanOutput(totalColumns, identifierCols, lowConfCols, hiddenClues, allFindings);
    }

    private boolean isLowConfidenceNameOnly(Finding f) {
        return "name".equals(f.label()) && "low".equals(f.confidence());
    }

    private List<String> extractColumn(List<List<String>> rows, int colIdx) {
        List<String> vals = new ArrayList<>(rows.size());
        for (List<String> row : rows) {
            vals.add(row != null && colIdx < row.size() ? row.get(colIdx) : null);
        }
        return vals;
    }

    private Finding analyzeColumn(String fileId, String column, int ordinal, List<String> colValues) {
        String normHeader = column == null ? "" : column.trim().toLowerCase(Locale.ROOT);
        List<String> nonEmpty = colValues.stream()
            .filter(v -> v != null && !v.isBlank())
            .map(String::trim)
            .toList();
        List<String> samples = sampler.sample(colValues);

        // 1. USN / Roll Number check
        if (!samples.isEmpty()) {
            long usnMatches = samples.stream().filter(s -> USN_PATTERN.matcher(s.toUpperCase(Locale.ROOT)).matches()).count();
            if ((double) usnMatches / samples.size() >= 0.7) {
                List<String> reasons = new ArrayList<>();
                if (normHeader.contains("usn") || normHeader.contains("roll")) {
                    reasons.add("header_hint");
                }
                reasons.add("roll_number_regex");
                return new Finding(
                    fileId, column, ordinal, true, "roll_number", "high",
                    reasons,
                    "Roll number format found. The number itself encodes branch and batch.",
                    List.of(new Clue(
                        "roll_number_encoding",
                        List.of("branch", "batch"),
                        "Branch code and joining year can be decoded."
                    )),
                    null,
                    maskRollNumber(samples.get(0))
                );
            }
        }

        // 2. Aadhaar & 12-digit Verhoeff trap
        DetectionResult aadhaarRes = aadhaarDetector.evaluate(samples);
        HeaderMatchResult aadhaarHeader = headerMatcher.match(column, IdentifierType.AADHAAR);
        if (aadhaarRes.matchRate() >= 0.5) {
            double cRate = aadhaarRes.checksumRate() == null ? 0.0 : aadhaarRes.checksumRate();
            if (cRate >= 0.8) {
                String conf = aadhaarHeader.isMatch() ? "high" : "medium";
                List<String> reasons = new ArrayList<>();
                if (aadhaarHeader.isMatch()) {
                    reasons.add("header_hint");
                }
                reasons.add(String.format(Locale.ROOT, "valid_ratio_%.2f", aadhaarRes.matchRate()));
                reasons.add("verhoeff_pass");
                String masked = findFirstMasked(samples, aadhaarDetector, IdentifierType.AADHAAR);
                return new Finding(
                    fileId, column, ordinal, true, "aadhaar", conf,
                    reasons,
                    aadhaarHeader.isMatch()
                        ? "Header matches and sampled values pass the Aadhaar format and Verhoeff checksum."
                        : "Values pass the 12-digit Aadhaar format and Verhoeff checksum despite a neutral header.",
                    List.of(), null, masked
                );
            } else if (isAllDigitsOfLength(samples, TWELVE_DIGITS)) {
                return new Finding(
                    fileId, column, ordinal, false, "none", null,
                    List.of("verhoeff_fail"),
                    "Twelve digits, but the Verhoeff checksum fails, so it is not treated as an Aadhaar number.",
                    List.of(), null, null
                );
            }
        }

        // 3. PAN + structural clue
        DetectionResult panRes = panDetector.evaluate(samples);
        HeaderMatchResult panHeader = headerMatcher.match(column, IdentifierType.PAN);
        if (panRes.matchRate() >= 0.5) {
            String conf = (panHeader.isMatch() || panRes.matchRate() >= 0.8) ? "high" : "medium";
            List<String> reasons = new ArrayList<>();
            if (panHeader.isMatch()) {
                reasons.add("header_hint");
            }
            reasons.add(String.format(Locale.ROOT, "valid_ratio_%.2f", panRes.matchRate()));
            String masked = findFirstMasked(samples, panDetector, IdentifierType.PAN);
            return new Finding(
                fileId, column, ordinal, true, "pan", conf,
                reasons,
                "PAN format detected. The 4th and 5th characters reveal holder type and surname initial.",
                List.of(new Clue(
                    "pan_holder_and_initial",
                    List.of("holder_type", "surname_initial"),
                    "Fourth character indicates holder category and fifth indicates surname initial."
                )),
                null, masked
            );
        }

        // 4. Phone & 10-digit non-mobile trap
        DetectionResult phoneRes = phoneDetector.evaluate(samples);
        HeaderMatchResult phoneHeader = headerMatcher.match(column, IdentifierType.PHONE);
        if (phoneRes.matchRate() >= 0.5) {
            String conf = (phoneHeader.isMatch() || phoneRes.matchRate() >= 0.8) ? "high" : "medium";
            List<String> reasons = new ArrayList<>();
            if (phoneHeader.isMatch()) {
                reasons.add("header_hint");
            }
            reasons.add(String.format(Locale.ROOT, "valid_ratio_%.2f", phoneRes.matchRate()));
            String masked = findFirstMasked(samples, phoneDetector, IdentifierType.PHONE);
            return new Finding(
                fileId, column, ordinal, true, "phone", conf,
                reasons,
                "10-digit Indian mobile number pattern detected.",
                List.of(), null, masked
            );
        } else if (!samples.isEmpty() && isAllDigitsOfLength(samples, TEN_DIGITS)) {
            return new Finding(
                fileId, column, ordinal, false, "none", null,
                List.of("phone_rule_not_met"),
                "Ten-digit number does not match Indian mobile prefix rules (6-9), so it is cleared.",
                List.of(), null, null
            );
        }

        // 5. Email
        DetectionResult emailRes = emailDetector.evaluate(samples);
        HeaderMatchResult emailHeader = headerMatcher.match(column, IdentifierType.EMAIL);
        if (emailRes.matchRate() >= 0.5) {
            String conf = (emailHeader.isMatch() || emailRes.matchRate() >= 0.8) ? "high" : "medium";
            List<String> reasons = new ArrayList<>();
            if (emailHeader.isMatch()) {
                reasons.add("header_hint");
            }
            reasons.add(String.format(Locale.ROOT, "valid_ratio_%.2f", emailRes.matchRate()));
            String masked = findFirstMasked(samples, emailDetector, IdentifierType.EMAIL);
            return new Finding(
                fileId, column, ordinal, true, "email", conf,
                reasons,
                "Personal email address pattern detected.",
                List.of(), null, masked
            );
        }

        // 6. Free-text embedded PII scan across all rows (e.g., remarks)
        if (isFreeTextCandidate(normHeader, nonEmpty)) {
            int phoneHits = 0;
            int emailHits = 0;
            for (String val : nonEmpty) {
                Matcher pm = EMBEDDED_PHONE.matcher(val);
                while (pm.find()) {
                    phoneHits++;
                }
                Matcher em = EMBEDDED_EMAIL.matcher(val);
                while (em.find()) {
                    emailHits++;
                }
            }
            if (phoneHits > 0 || emailHits > 0) {
                Map<String, Integer> hitCounts = new LinkedHashMap<>();
                hitCounts.put("phone", phoneHits);
                hitCounts.put("email", emailHits);
                return new Finding(
                    fileId, column, ordinal, true, "free_text", "medium",
                    List.of("free_text_scan"),
                    "Free text contains embedded phone numbers and/or email addresses.",
                    List.of(),
                    hitCounts,
                    null
                );
            }
        }

        // 7. Social-category clue on non-identifier column (e.g., scheme)
        if (normHeader.contains("scheme") && nonEmpty.stream().anyMatch(v -> SOCIAL_CATEGORY_SCHEME.matcher(v).find())) {
            return new Finding(
                fileId, column, ordinal, false, "none", null,
                List.of("social_category_clue"),
                "Scheme names can imply a student's social category and require review before release.",
                List.of(new Clue(
                    "implies_social_category",
                    List.of("category"),
                    "The scheme name implies a social category."
                )),
                null, null
            );
        }

        // 8. Low-confidence name header hint
        if (normHeader.equals("name") || normHeader.equals("student_name") || normHeader.equals("full_name")) {
            String masked = nonEmpty.isEmpty() ? null : Masker.maskGeneric(nonEmpty.get(0));
            return new Finding(
                fileId, column, ordinal, true, "name", "low",
                List.of("header_hint"),
                "Column header suggests personal names.",
                List.of(), null, masked
            );
        }

        // 9. Clean / non-flagged column
        return new Finding(
            fileId, column, ordinal, false, "none", null,
            List.of(),
            "No direct identifier pattern detected.",
            List.of(), null, null
        );
    }

    private boolean isAllDigitsOfLength(List<String> samples, Pattern pattern) {
        if (samples.isEmpty()) {
            return false;
        }
        long hits = samples.stream()
            .filter(s -> pattern.matcher(s.replaceAll("[\\s-]", "")).matches())
            .count();
        return (double) hits / samples.size() >= 0.5;
    }

    private boolean isFreeTextCandidate(String normHeader, List<String> nonEmpty) {
        if (normHeader.contains("remark") || normHeader.contains("note") || normHeader.contains("comment")) {
            return true;
        }
        return nonEmpty.stream().anyMatch(v -> v.length() > 25 && v.contains(" "));
    }

    private String maskRollNumber(String sample) {
        if (sample == null || sample.length() < 4) {
            return "XXXX";
        }
        return sample.charAt(0) + "XX" + sample.substring(3, Math.min(5, sample.length())) + "XX...";
    }

    private String findFirstMasked(
        List<String> samples,
        com.datamap.engine.detector.IdentifierDetector detector,
        IdentifierType type
    ) {
        for (String s : samples) {
            if (detector.matchesFormat(s)) {
                return Masker.mask(s, type);
            }
        }
        return null;
    }
}

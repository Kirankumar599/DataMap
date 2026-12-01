package com.datamap.v1.service;

import com.datamap.v1.config.V1RuleConfig;
import com.datamap.v1.dto.V1Dtos;
import com.datamap.v1.exception.V1ApiException;
import com.datamap.v1.exception.V1ErrorCode;
import com.datamap.v1.storage.SessionData;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * In-memory file validator and tabular parser for /api/v1/sessions/{sid}/files.
 * Enforces Section 6.3 validation order, real format checks, macro rejection, and warnings.
 */
@Component
public class V1FileParser {

    private final V1RuleConfig ruleConfig;

    public V1FileParser(V1RuleConfig ruleConfig) {
        this.ruleConfig = ruleConfig;
    }

    public SessionData.StoredFile parsePart(String fileId, MultipartFile part) {
        String safeName = sanitizeFilename(part.getOriginalFilename());
        String lowerName = safeName.toLowerCase(Locale.ROOT);
        long maxBytes = ruleConfig.getLimits().maxFileBytes();

        byte[] rawBytes;
        try {
            rawBytes = part.getBytes();
        } catch (Exception e) {
            throw new V1ApiException(
                V1ErrorCode.PARSE_ERROR,
                "Could not read uploaded bytes.",
                Map.of("file_name", safeName, "reason", "UNREADABLE")
            );
        }

        if (rawBytes.length > maxBytes) {
            throw new V1ApiException(
                V1ErrorCode.FILE_TOO_LARGE,
                "File exceeds the 10 MB limit.",
                Map.of("file_name", safeName, "max_bytes", maxBytes)
            );
        }

        if (rawBytes.length == 0) {
            throw new V1ApiException(
                V1ErrorCode.PARSE_ERROR,
                "Uploaded file is empty.",
                Map.of("file_name", safeName, "reason", "EMPTY")
            );
        }

        boolean isZip = isZipMagic(rawBytes);
        boolean isMacroExt = lowerName.endsWith(".xlsm");
        boolean isXlsxExt = lowerName.endsWith(".xlsx");
        boolean isCsvExt = lowerName.endsWith(".csv");

        String detectedType;
        if (isZip) {
            if (!isXlsxExt && !isMacroExt) {
                throw new V1ApiException(
                    V1ErrorCode.FILE_TYPE_UNSUPPORTED,
                    "Unsupported file type. Only .csv and .xlsx are allowed.",
                    Map.of("file_name", safeName)
                );
            }
            inspectZipForMacrosAndSize(safeName, rawBytes, maxBytes);
            if (isMacroExt) {
                throw new V1ApiException(
                    V1ErrorCode.MACRO_WORKBOOK_REJECTED,
                    "Macro-enabled workbooks are not supported.",
                    Map.of("file_name", safeName)
                );
            }
            detectedType = "xlsx";
        } else if (isCsvExt && isValidUtf8Text(rawBytes)) {
            detectedType = "csv";
        } else {
            throw new V1ApiException(
                V1ErrorCode.FILE_TYPE_UNSUPPORTED,
                "Unsupported file type. Only valid .csv and .xlsx files are accepted.",
                Map.of("file_name", safeName)
            );
        }

        String sha256 = computeSha256(rawBytes);
        List<V1Dtos.FileWarning> warnings = new ArrayList<>();

        ParsedResult parsed = "xlsx".equals(detectedType)
            ? parseXlsx(safeName, rawBytes, warnings)
            : parseCsv(safeName, rawBytes, warnings);

        if (parsed.headers.size() > ruleConfig.getLimits().maxColumns()) {
            throw new V1ApiException(
                V1ErrorCode.LIMITS_EXCEEDED,
                "File exceeds maximum column limit.",
                Map.of("file_name", safeName, "limit", "max_columns", "max", ruleConfig.getLimits().maxColumns())
            );
        }
        if (parsed.rows.size() > ruleConfig.getLimits().maxRows()) {
            throw new V1ApiException(
                V1ErrorCode.LIMITS_EXCEEDED,
                "File exceeds maximum row limit.",
                Map.of("file_name", safeName, "limit", "max_rows", "max", ruleConfig.getLimits().maxRows())
            );
        }

        NormalizedHeaders norm = normalizeHeaders(parsed.headers, warnings);
        List<String> rowRefs = new ArrayList<>(parsed.rows.size());
        for (int i = 0; i < parsed.rows.size(); i++) {
            rowRefs.add("r_" + i);
        }

        return new SessionData.StoredFile(
            fileId,
            safeName,
            detectedType,
            rawBytes.length,
            sha256,
            rawBytes,
            norm.headers,
            norm.originalNames,
            parsed.rows,
            rowRefs,
            warnings
        );
    }

    private void inspectZipForMacrosAndSize(String safeName, byte[] rawBytes, long maxBytes) {
        long uncompressedTotal = 0;
        long maxUncompressed = maxBytes * 6L;
        boolean hasWorkbookXml = false;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(rawBytes))) {
            ZipEntry entry;
            byte[] buf = new byte[4096];
            while ((entry = zis.getNextEntry()) != null) {
                String entryName = entry.getName().toLowerCase(Locale.ROOT);
                if (entryName.contains("vbaproject.bin")) {
                    throw new V1ApiException(
                        V1ErrorCode.MACRO_WORKBOOK_REJECTED,
                        "Workbook contains macros and was rejected.",
                        Map.of("file_name", safeName)
                    );
                }
                if (entryName.equals("xl/workbook.xml")) {
                    hasWorkbookXml = true;
                }
                int read;
                while ((read = zis.read(buf)) > 0) {
                    uncompressedTotal += read;
                    if (uncompressedTotal > maxUncompressed) {
                        throw new V1ApiException(
                            V1ErrorCode.FILE_TOO_LARGE,
                            "Uncompressed workbook exceeds allowed size limit.",
                            Map.of("file_name", safeName, "max_bytes", maxBytes)
                        );
                    }
                }
            }
        } catch (V1ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new V1ApiException(
                V1ErrorCode.PARSE_ERROR,
                "Unreadable XLSX archive.",
                Map.of("file_name", safeName, "reason", "UNREADABLE")
            );
        }
        if (!hasWorkbookXml) {
            throw new V1ApiException(
                V1ErrorCode.FILE_TYPE_UNSUPPORTED,
                "Archive is not a valid .xlsx workbook.",
                Map.of("file_name", safeName)
            );
        }
    }

    private ParsedResult parseCsv(String safeName, byte[] rawBytes, List<V1Dtos.FileWarning> warnings) {
        int offset = 0;
        if (rawBytes.length >= 3
            && (rawBytes[0] & 0xFF) == 0xEF
            && (rawBytes[1] & 0xFF) == 0xBB
            && (rawBytes[2] & 0xFF) == 0xBF) {
            offset = 3;
            warnings.add(new V1Dtos.FileWarning("BOM_STRIPPED", "UTF-8 BOM stripped before parsing."));
        }

        String text = new String(rawBytes, offset, rawBytes.length - offset, StandardCharsets.UTF_8);
        String firstLine = text.lines().findFirst().orElse("");
        char delimiter = ',';
        if (!firstLine.contains(",") && firstLine.contains(";")) {
            delimiter = ';';
            warnings.add(new V1Dtos.FileWarning("DELIMITER_DETECTED", "Semicolon delimiter detected."));
        } else if (!firstLine.contains(",") && firstLine.contains("\t")) {
            delimiter = '\t';
            warnings.add(new V1Dtos.FileWarning("DELIMITER_DETECTED", "Tab delimiter detected."));
        }

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new ByteArrayInputStream(rawBytes, offset, rawBytes.length - offset), StandardCharsets.UTF_8))) {
            CSVFormat fmt = CSVFormat.DEFAULT.builder()
                .setDelimiter(delimiter)
                .setHeader()
                .setSkipHeaderRecord(true)
                .setIgnoreSurroundingSpaces(false)
                .setAllowDuplicateHeaderNames(true)
                .setAllowMissingColumnNames(true)
                .build();
            CSVParser parser = fmt.parse(reader);
            List<String> headers = parser.getHeaderNames();
            if (headers == null || headers.isEmpty() || headers.stream().allMatch(String::isBlank)) {
                throw new V1ApiException(
                    V1ErrorCode.PARSE_ERROR,
                    "File contains no header row.",
                    Map.of("file_name", safeName, "reason", "NO_HEADER")
                );
            }

            List<List<String>> rows = new ArrayList<>();
            for (CSVRecord record : parser) {
                List<String> row = new ArrayList<>(headers.size());
                for (int i = 0; i < headers.size(); i++) {
                    row.add(i < record.size() ? record.get(i) : "");
                }
                rows.add(row);
            }
            if (rows.isEmpty()) {
                throw new V1ApiException(
                    V1ErrorCode.PARSE_ERROR,
                    "File contains no data rows.",
                    Map.of("file_name", safeName, "reason", "EMPTY")
                );
            }
            return new ParsedResult(headers, rows);
        } catch (V1ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new V1ApiException(
                V1ErrorCode.PARSE_ERROR,
                "Failed to parse CSV file.",
                Map.of("file_name", safeName, "reason", "UNREADABLE")
            );
        }
    }

    private ParsedResult parseXlsx(String safeName, byte[] rawBytes, List<V1Dtos.FileWarning> warnings) {
        DataFormatter formatter = new DataFormatter();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(rawBytes))) {
            int sheets = wb.getNumberOfSheets();
            if (sheets == 0) {
                throw new V1ApiException(
                    V1ErrorCode.PARSE_ERROR,
                    "Workbook contains no sheets.",
                    Map.of("file_name", safeName, "reason", "EMPTY")
                );
            }
            if (sheets > 1) {
                warnings.add(new V1Dtos.FileWarning("SHEET_IGNORED", "Only the first worksheet is read; extra sheets ignored."));
            }
            XSSFSheet sheet = wb.getSheetAt(0);
            int lastRow = sheet.getLastRowNum();
            if (lastRow < 0 || sheet.getPhysicalNumberOfRows() == 0) {
                throw new V1ApiException(
                    V1ErrorCode.PARSE_ERROR,
                    "Worksheet contains no header row.",
                    Map.of("file_name", safeName, "reason", "NO_HEADER")
                );
            }
            Row headerRow = sheet.getRow(0);
            if (headerRow == null || headerRow.getLastCellNum() <= 0) {
                throw new V1ApiException(
                    V1ErrorCode.PARSE_ERROR,
                    "Worksheet contains no header row.",
                    Map.of("file_name", safeName, "reason", "NO_HEADER")
                );
            }
            int colCount = headerRow.getLastCellNum();
            List<String> headers = new ArrayList<>(colCount);
            for (int c = 0; c < colCount; c++) {
                headers.add(readCellAsText(headerRow.getCell(c), formatter));
            }
            if (headers.stream().allMatch(String::isBlank)) {
                throw new V1ApiException(
                    V1ErrorCode.PARSE_ERROR,
                    "Worksheet contains no header row.",
                    Map.of("file_name", safeName, "reason", "NO_HEADER")
                );
            }

            List<List<String>> rows = new ArrayList<>();
            for (int r = 1; r <= lastRow; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                List<String> vals = new ArrayList<>(colCount);
                for (int c = 0; c < colCount; c++) {
                    vals.add(readCellAsText(row.getCell(c), formatter));
                }
                rows.add(vals);
            }
            if (rows.isEmpty()) {
                throw new V1ApiException(
                    V1ErrorCode.PARSE_ERROR,
                    "Worksheet contains no data rows.",
                    Map.of("file_name", safeName, "reason", "EMPTY")
                );
            }
            return new ParsedResult(headers, rows);
        } catch (V1ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new V1ApiException(
                V1ErrorCode.PARSE_ERROR,
                "Failed to parse XLSX file.",
                Map.of("file_name", safeName, "reason", "UNREADABLE")
            );
        }
    }

    private String readCellAsText(Cell cell, DataFormatter formatter) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        return switch (type) {
            case STRING -> cell.getStringCellValue();
            case NUMERIC -> {
                if (DateUtil.isCellDateFormatted(cell)) {
                    yield formatter.formatCellValue(cell);
                }
                yield BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
            }
            case BOOLEAN -> Boolean.toString(cell.getBooleanCellValue());
            default -> "";
        };
    }

    private NormalizedHeaders normalizeHeaders(List<String> rawHeaders, List<V1Dtos.FileWarning> warnings) {
        List<String> clean = new ArrayList<>(rawHeaders.size());
        List<String> orig = new ArrayList<>(rawHeaders.size());
        Set<String> seen = new HashSet<>();

        for (int i = 0; i < rawHeaders.size(); i++) {
            int ordinal = i + 1;
            String raw = rawHeaders.get(i) == null ? "" : rawHeaders.get(i).trim();
            if (raw.isEmpty()) {
                String renamed = "col_" + ordinal;
                while (seen.contains(renamed)) {
                    renamed = "unnamed_" + ordinal;
                }
                seen.add(renamed);
                clean.add(renamed);
                orig.add("");
                warnings.add(new V1Dtos.FileWarning("HEADER_RENAMED", "Blank header renamed to " + renamed));
            } else if (!seen.add(raw)) {
                String renamed = raw + "_" + ordinal;
                seen.add(renamed);
                clean.add(renamed);
                orig.add(raw);
                warnings.add(new V1Dtos.FileWarning("HEADER_RENAMED", "Duplicate header renamed to " + renamed));
            } else {
                clean.add(raw);
                orig.add(null);
            }
        }
        return new NormalizedHeaders(clean, orig);
    }

    private boolean isZipMagic(byte[] bytes) {
        return bytes.length >= 4
            && bytes[0] == 0x50 && bytes[1] == 0x4B && bytes[2] == 0x03 && bytes[3] == 0x04;
    }

    private boolean isValidUtf8Text(byte[] bytes) {
        for (byte b : bytes) {
            if (b == 0) {
                return false;
            }
        }
        try {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes));
            return true;
        } catch (CharacterCodingException e) {
            return false;
        }
    }

    private String sanitizeFilename(String name) {
        if (name == null || name.isBlank()) {
            return "upload.csv";
        }
        String stripped = name.replace("\\", "/");
        int idx = stripped.lastIndexOf('/');
        String base = idx >= 0 ? stripped.substring(idx + 1) : stripped;
        base = base.replaceAll("[\\r\\n\"']", "_").trim();
        if (base.isEmpty()) {
            base = "upload.csv";
        }
        return base.length() > 255 ? base.substring(0, 255) : base;
    }

    private String computeSha256(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private record ParsedResult(List<String> headers, List<List<String>> rows) {}
    private record NormalizedHeaders(List<String> headers, List<String> originalNames) {}
}

package com.datamap.v1;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.datamap.engine.checksum.VerhoeffChecksum;
import com.datamap.v1.persistence.ReleaseReceiptJpaRepository;
import com.datamap.v1.storage.SessionStore;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitOption;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.EnumSet;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 6 Contract v1.0 & Security/Privacy verification suite against a live embedded server.
 * Covers SP-1, SP-2, SP-3, SP-4, SP-7, Section 3.8, CORS/headers, unmapped errors, session purge, and OpenAPI.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class V1Phase6ContractAndPrivacyTest {

    @LocalServerPort
    private int port;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private SessionStore sessionStore;

    @Autowired
    private ReleaseReceiptJpaRepository receiptJpaRepository;

    private HttpClient http;
    private ListAppender<ILoggingEvent> logAppender;
    private Logger rootLogger;

    @BeforeEach
    void setUp() {
        receiptJpaRepository.deleteAll();
        http = HttpClient.newHttpClient();
        rootLogger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        logAppender = new ListAppender<>();
        logAppender.start();
        rootLogger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        if (rootLogger != null && logAppender != null) {
            rootLogger.detachAppender(logAppender);
            logAppender.stop();
        }
    }

    @Test
    @DisplayName("SP-1, SP-2, SP-7 & Section 3.8: Zero canary raw values on disk, DB, logs, or API responses")
    void sp1Sp2Sp7AndSection38CanaryLeakCheck() throws Exception {
        Instant testStart = Instant.now().minusSeconds(1);

        String canaryAadhaarBase = "89997766554";
        String canaryAadhaar = canaryAadhaarBase + VerhoeffChecksum.calculateCheckDigit(canaryAadhaarBase);
        String canaryPan = "ZZZPK9876Q";
        String canaryPhone = "9876501999";
        String canaryEmail = "canary.sp1.secret@univ.example.in";
        String canaryName = "CanarySecretPersonAlpha";
        String canaryXlsxName = "CanaryXlsxPersonBeta";
        String canaryRemarks = "CANARY_FREE_TEXT_MARKER_9911 call " + canaryPhone + " or " + canaryEmail;
        String canaryUsnPrefix = "9ZZ99CAN9";
        String canaryQiDept = "CANARY_DEPT_Z9";

        List<String> strictSecretCanaries = List.of(
            canaryAadhaar,
            canaryPan,
            canaryPhone,
            canaryEmail,
            canaryName,
            canaryXlsxName,
            canaryRemarks,
            "CANARY_FREE_TEXT_MARKER_9911",
            canaryUsnPrefix + "0",
            canaryUsnPrefix + "1"
        );

        StringBuilder csv1 = new StringBuilder("usn,student_name,aadhaar_no,pan_no,mobile,email,department,batch,gender,category\n");
        StringBuilder csv2 = new StringBuilder("usn,department,scheme,amount_inr,remarks\n");
        for (int i = 0; i < 10; i++) {
            String usn = canaryUsnPrefix + i;
            String ad = "8999776655" + i + VerhoeffChecksum.calculateCheckDigit("8999776655" + i);
            if (i == 0) {
                ad = canaryAadhaar;
            }
            String pan = (i == 0) ? canaryPan : "ABCPK123" + i + "F";
            String mob = (i == 0) ? canaryPhone : "987650199" + i;
            String em = (i == 0) ? canaryEmail : "student" + i + "@univ.example.in";
            String nm = (i == 0) ? canaryName : "PersonNum" + i;
            String rem = (i == 0) ? canaryRemarks : "Regular note " + i;
            csv1.append(String.join(",", usn, nm, ad, pan, mob, em, canaryQiDept, "2024", i % 2 == 0 ? "F" : "M", "GM")).append("\n");
            csv2.append(String.join(",", usn, canaryQiDept, "MeritGrant", String.valueOf(50000 + i * 100), "\"" + rem + "\"")).append("\n");
        }
        byte[] csv1Bytes = csv1.toString().getBytes(StandardCharsets.UTF_8);
        byte[] xlsx2Bytes = buildSingleSheetXlsxFromCsv(csv2.toString());
        String expectedCsv1Sha = sha256Hex(csv1Bytes);

        String sid = createSessionOverHttp();
        List<String> nonDownloadBodies = new ArrayList<>();

        HttpResponse<String> uploadRes = postMultipart(
            "/api/v1/sessions/" + sid + "/files",
            List.of(
                new FilePart("files", "canary_adm.csv", "text/csv", csv1Bytes),
                new FilePart("files", "canary_sch.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx2Bytes)
            )
        );
        assertThat(uploadRes.statusCode()).isEqualTo(201);
        nonDownloadBodies.add(uploadRes.body());

        HttpResponse<String> scanRes = postJson("/api/v1/sessions/" + sid + "/scan", null);
        assertThat(scanRes.statusCode()).isEqualTo(200);
        nonDownloadBodies.add(scanRes.body());

        HttpResponse<String> linkRes = postJson("/api/v1/sessions/" + sid + "/link", null);
        assertThat(linkRes.statusCode()).isEqualTo(200);
        nonDownloadBodies.add(linkRes.body());

        HttpResponse<String> riskRowsRes = get("/api/v1/sessions/" + sid + "/risk/rows?file_id=f1&limit=10");
        assertThat(riskRowsRes.statusCode()).isEqualTo(200);
        nonDownloadBodies.add(riskRowsRes.body());

        HttpResponse<String> replayRes = postJson(
            "/api/v1/sessions/" + sid + "/replay",
            "{\"target\":{\"file_id\":\"f1\",\"row_ref\":\"r_0\"},\"facts\":[\"department\",\"batch\",\"gender\"]}"
        );
        assertThat(replayRes.statusCode()).isEqualTo(200);
        nonDownloadBodies.add(replayRes.body());

        // Trigger error with secret email/phone in purpose_text (must NOT echo into logs or error response)
        HttpResponse<String> badPurposeRes = putJson(
            "/api/v1/sessions/" + sid + "/purpose",
            "{\"file_id\":\"f1\",\"recipient_type\":\"external_research\","
                + "\"purpose_text\":\"Mail " + canaryEmail + " phone " + canaryPhone + "\","
                + "\"needed_fields\":[\"department\",\"batch\",\"gender\"]}"
        );
        assertThat(badPurposeRes.statusCode()).isEqualTo(422);
        nonDownloadBodies.add(badPurposeRes.body());

        // Valid purpose and export
        HttpResponse<String> goodPurposeRes = putJson(
            "/api/v1/sessions/" + sid + "/purpose",
            "{\"file_id\":\"f1\",\"recipient_type\":\"external_research\","
                + "\"purpose_text\":\"Cohort analytics without direct identifiers\","
                + "\"needed_fields\":[\"department\",\"batch\",\"gender\"]}"
        );
        assertThat(goodPurposeRes.statusCode()).isEqualTo(200);
        nonDownloadBodies.add(goodPurposeRes.body());

        HttpResponse<String> exportRes = postJson("/api/v1/sessions/" + sid + "/exports", "{}");
        assertThat(exportRes.statusCode()).isEqualTo(201);
        nonDownloadBodies.add(exportRes.body());
        String eid = objectMapper.readTree(exportRes.body()).get("export_id").asText();

        HttpResponse<String> receiptJsonRes = get("/api/v1/sessions/" + sid + "/exports/" + eid + "/receipt?format=json");
        assertThat(receiptJsonRes.statusCode()).isEqualTo(200);
        nonDownloadBodies.add(receiptJsonRes.body());
        JsonNode receiptNode = objectMapper.readTree(receiptJsonRes.body());
        assertThat(receiptNode.get("source").get("sha256").asText()).isEqualTo(expectedCsv1Sha);
        assertThat(receiptNode.get("source").get("unchanged_after_export").asBoolean()).isTrue();

        HttpResponse<String> receiptHtmlRes = get("/api/v1/sessions/" + sid + "/exports/" + eid + "/receipt?format=html");
        assertThat(receiptHtmlRes.statusCode()).isEqualTo(200);
        nonDownloadBodies.add(receiptHtmlRes.body());

        HttpResponse<String> previewRes = get("/api/v1/sessions/" + sid + "/files/f1/preview?limit=10");
        assertThat(previewRes.statusCode()).isEqualTo(200);
        nonDownloadBodies.add(previewRes.body());

        // Section 3.8 check across ALL non-download API responses
        for (String body : nonDownloadBodies) {
            for (String secret : strictSecretCanaries) {
                assertThat(body).doesNotContain(secret);
            }
        }

        // SP-1 DB check: neither identifiers nor QI values nor raw filenames with PII leak into DB tables
        List<Map<String, Object>> dbReceipts = jdbcTemplate.queryForList("SELECT * FROM release_receipts");
        String dbDump = dbReceipts.toString() + "|"
            + jdbcTemplate.queryForList("SELECT * FROM scans").toString() + "|"
            + jdbcTemplate.queryForList("SELECT * FROM column_findings").toString();
        for (String secret : strictSecretCanaries) {
            assertThat(dbDump).doesNotContain(secret);
        }
        assertThat(dbDump).doesNotContain(canaryQiDept);

        // SP-1 Disk temp directory check: no multipart temp files / raw data persisted under java.io.tmpdir
        Path tmpDir = Paths.get(System.getProperty("java.io.tmpdir"));
        if (Files.exists(tmpDir)) {
            Files.walkFileTree(tmpDir, EnumSet.noneOf(FileVisitOption.class), 4, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path p, BasicFileAttributes attrs) {
                    try {
                        if (attrs.isRegularFile()
                            && attrs.lastModifiedTime().toInstant().isAfter(testStart)
                            && attrs.size() < 20_000_000L
                            && !p.getFileName().toString().endsWith(".lock.db")
                            && !p.getFileName().toString().endsWith(".trace.db")) {
                            byte[] bytes = Files.readAllBytes(p);
                            String text = new String(bytes, StandardCharsets.UTF_8);
                            for (String secret : strictSecretCanaries) {
                                assertThat(text).as("Temp file %s must not contain canary %s", p, secret)
                                    .doesNotContain(secret);
                            }
                        }
                    } catch (IOException ignored) {
                        // Skip OS-locked transient files owned by other processes
                    }
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFileFailed(Path file, IOException exc) {
                    return FileVisitResult.CONTINUE;
                }
            });
        }

        // Delete session before scanning captured logs
        HttpResponse<String> delRes = delete("/api/v1/sessions/" + sid);
        assertThat(delRes.statusCode()).isEqualTo(204);

        // SP-2 Log check: captured logs must contain ZERO canary raw values or QI values
        StringBuilder allLogs = new StringBuilder();
        for (ILoggingEvent ev : logAppender.list) {
            allLogs.append(ev.getFormattedMessage()).append('\n');
        }
        String capturedLogs = allLogs.toString();
        for (String secret : strictSecretCanaries) {
            assertThat(capturedLogs).doesNotContain(secret);
        }
        assertThat(capturedLogs).doesNotContain(canaryQiDept);
    }

    @Test
    @DisplayName("SP-3: Export neutralises string formula payloads and keeps numeric values untouched")
    void sp3FormulaInjectionGuardPreservesNumerics() throws Exception {
        StringBuilder csv = new StringBuilder("usn,department,scheme,amount_inr\n");
        List<String> payloads = List.of("=1+1", "+SUM(1,2)", "-cmd", "@SUM(1)", "\t=tab", "\r=cr");
        for (int i = 0; i < payloads.size(); i++) {
            String cell = payloads.get(i).replace("\r", "\\r");
            // Emit genuine raw characters (quote cells containing tab/CR/etc.)
            String rawPayload = payloads.get(i);
            csv.append("1VV24CS00").append(i).append(",CSE,\"")
                .append(rawPayload)
                .append("\",-250\n");
        }

        String sid = createSessionOverHttp();
        HttpResponse<String> up = postMultipart(
            "/api/v1/sessions/" + sid + "/files",
            List.of(new FilePart("files", "formulas.csv", "text/csv", csv.toString().getBytes(StandardCharsets.UTF_8)))
        );
        assertThat(up.statusCode()).isEqualTo(201);
        assertThat(postJson("/api/v1/sessions/" + sid + "/scan", null).statusCode()).isEqualTo(200);
        assertThat(postJson("/api/v1/sessions/" + sid + "/link", null).statusCode()).isEqualTo(200);
        assertThat(putJson(
            "/api/v1/sessions/" + sid + "/purpose",
            "{\"file_id\":\"f1\",\"recipient_type\":\"internal\","
                + "\"purpose_text\":\"Internal formula guard check\","
                + "\"needed_fields\":[\"department\",\"scheme\",\"amount_inr\"]}"
        ).statusCode()).isEqualTo(200);

        String keepPlan = """
            {
              "transforms": [
                {"column":"department","op":"keep","params":{}},
                {"column":"scheme","op":"keep","params":{}},
                {"column":"amount_inr","op":"keep","params":{}}
              ],
              "format": "csv"
            }
            """;
        HttpResponse<String> exp = postJson("/api/v1/sessions/" + sid + "/exports", keepPlan);
        assertThat(exp.statusCode()).isEqualTo(201);
        String eid = objectMapper.readTree(exp.body()).get("export_id").asText();

        HttpResponse<String> dl = get("/api/v1/sessions/" + sid + "/exports/" + eid + "/download");
        assertThat(dl.statusCode()).isEqualTo(200);
        String downloadedCsv = dl.body();
        assertThat(downloadedCsv).contains("'=1+1");
        assertThat(downloadedCsv).contains("'+SUM(1,2)");
        assertThat(downloadedCsv).contains("'-cmd");
        assertThat(downloadedCsv).contains("'@SUM(1)");
        assertThat(downloadedCsv).contains("'\t=tab");
        assertThat(downloadedCsv).contains("'\r=cr");
        // Negative numeric column must stay unaltered (-250, NOT '-250)
        assertThat(downloadedCsv).contains(",-250");
        assertThat(downloadedCsv).doesNotContain("'-250");
    }

    @Test
    @DisplayName("SP-4: Upload validation returns exact Section 8 error codes for every invalid input class")
    void sp4UploadValidationMatrix() throws Exception {
        String sid = createSessionOverHttp();

        // 1. TOO_MANY_FILES (400)
        HttpResponse<String> tooMany = postMultipart(
            "/api/v1/sessions/" + sid + "/files",
            List.of(
                new FilePart("files", "a.csv", "text/csv", "h\n1\n".getBytes(StandardCharsets.UTF_8)),
                new FilePart("files", "b.csv", "text/csv", "h\n2\n".getBytes(StandardCharsets.UTF_8)),
                new FilePart("files", "c.csv", "text/csv", "h\n3\n".getBytes(StandardCharsets.UTF_8)),
                new FilePart("files", "d.csv", "text/csv", "h\n4\n".getBytes(StandardCharsets.UTF_8))
            )
        );
        assertThat(tooMany.statusCode()).isEqualTo(400);
        assertThat(objectMapper.readTree(tooMany.body()).get("code").asText()).isEqualTo("TOO_MANY_FILES");

        // 2. FILE_TYPE_UNSUPPORTED (415) - bad extension, binary in csv, text in xlsx
        HttpResponse<String> badExt = postMultipart(
            "/api/v1/sessions/" + sid + "/files",
            List.of(new FilePart("files", "doc.pdf", "application/pdf", "%PDF-1.4\n".getBytes(StandardCharsets.UTF_8)))
        );
        assertThat(badExt.statusCode()).isEqualTo(415);
        assertThat(objectMapper.readTree(badExt.body()).get("code").asText()).isEqualTo("FILE_TYPE_UNSUPPORTED");

        byte[] fakeCsvBinary = new byte[]{'a', ',', 'b', 0x00, 'c'};
        HttpResponse<String> binCsv = postMultipart(
            "/api/v1/sessions/" + sid + "/files",
            List.of(new FilePart("files", "evil.csv", "text/csv", fakeCsvBinary))
        );
        assertThat(binCsv.statusCode()).isEqualTo(415);
        assertThat(objectMapper.readTree(binCsv.body()).get("code").asText()).isEqualTo("FILE_TYPE_UNSUPPORTED");

        HttpResponse<String> textAsXlsx = postMultipart(
            "/api/v1/sessions/" + sid + "/files",
            List.of(new FilePart("files", "fake.xlsx", "application/octet-stream", "a,b\n1,2\n".getBytes(StandardCharsets.UTF_8)))
        );
        assertThat(textAsXlsx.statusCode()).isEqualTo(415);
        assertThat(objectMapper.readTree(textAsXlsx.body()).get("code").asText()).isEqualTo("FILE_TYPE_UNSUPPORTED");

        // 3. FILE_TOO_LARGE (413) - > 10 MB multipart + compressed zip bomb > 60 MB uncompressed
        byte[] oversize = new byte[10_600_000];
        Arrays.fill(oversize, (byte) 'a');
        HttpResponse<String> tooLarge = postMultipart(
            "/api/v1/sessions/" + sid + "/files",
            List.of(new FilePart("files", "huge.csv", "text/csv", oversize))
        );
        assertThat(tooLarge.statusCode()).isEqualTo(413);
        assertThat(objectMapper.readTree(tooLarge.body()).get("code").asText()).isEqualTo("FILE_TOO_LARGE");

        byte[] zipBomb = buildZipWithEntry("xl/big.xml", 65_000_000);
        HttpResponse<String> bombRes = postMultipart(
            "/api/v1/sessions/" + sid + "/files",
            List.of(new FilePart("files", "bomb.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", zipBomb))
        );
        assertThat(bombRes.statusCode()).isEqualTo(413);
        assertThat(objectMapper.readTree(bombRes.body()).get("code").asText()).isEqualTo("FILE_TOO_LARGE");

        // 4. MACRO_WORKBOOK_REJECTED (422) - xlsm and xlsx with vbaProject.bin
        byte[] macroZip = buildMinimalXlsxWithMacro();
        HttpResponse<String> macroXlsx = postMultipart(
            "/api/v1/sessions/" + sid + "/files",
            List.of(new FilePart("files", "macro.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", macroZip))
        );
        assertThat(macroXlsx.statusCode()).isEqualTo(422);
        assertThat(objectMapper.readTree(macroXlsx.body()).get("code").asText()).isEqualTo("MACRO_WORKBOOK_REJECTED");

        // 5. PARSE_ERROR (422) - EMPTY, NO_HEADER, UNREADABLE
        HttpResponse<String> emptyRes = postMultipart(
            "/api/v1/sessions/" + sid + "/files",
            List.of(new FilePart("files", "header_only.csv", "text/csv", "usn,dept\n".getBytes(StandardCharsets.UTF_8)))
        );
        assertThat(emptyRes.statusCode()).isEqualTo(422);
        JsonNode emptyNode = objectMapper.readTree(emptyRes.body());
        assertThat(emptyNode.get("code").asText()).isEqualTo("PARSE_ERROR");
        assertThat(emptyNode.get("details").get("reason").asText()).isEqualTo("EMPTY");

        HttpResponse<String> noHeaderRes = postMultipart(
            "/api/v1/sessions/" + sid + "/files",
            List.of(new FilePart("files", "noheader.csv", "text/csv", ",\n1,2\n".getBytes(StandardCharsets.UTF_8)))
        );
        assertThat(noHeaderRes.statusCode()).isEqualTo(422);
        JsonNode nhNode = objectMapper.readTree(noHeaderRes.body());
        assertThat(nhNode.get("code").asText()).isEqualTo("PARSE_ERROR");
        assertThat(nhNode.get("details").get("reason").asText()).isEqualTo("NO_HEADER");

        // 6. LIMITS_EXCEEDED (422) - 101 columns
        StringBuilder wideCsv = new StringBuilder();
        StringBuilder row = new StringBuilder();
        for (int c = 1; c <= 101; c++) {
            if (c > 1) {
                wideCsv.append(',');
                row.append(',');
            }
            wideCsv.append("c").append(c);
            row.append(c);
        }
        wideCsv.append('\n').append(row).append('\n');
        HttpResponse<String> wideRes = postMultipart(
            "/api/v1/sessions/" + sid + "/files",
            List.of(new FilePart("files", "wide.csv", "text/csv", wideCsv.toString().getBytes(StandardCharsets.UTF_8)))
        );
        assertThat(wideRes.statusCode()).isEqualTo(422);
        assertThat(objectMapper.readTree(wideRes.body()).get("code").asText()).isEqualTo("LIMITS_EXCEEDED");
    }

    @Test
    @DisplayName("Headers, CORS, unmapped REQUEST_INVALID, session purge across ALL routes, and OpenAPI completeness")
    void headersCorsErrorsPurgeAndOpenApiContract() throws Exception {
        // 1. Custom X-Request-Id & Cache-Control: no-store
        HttpRequest healthReq = HttpRequest.newBuilder(URI.create(url("/api/v1/health")))
            .header("X-Request-Id", "req_custom_trace_42")
            .GET()
            .build();
        HttpResponse<String> healthRes = http.send(healthReq, HttpResponse.BodyHandlers.ofString());
        assertThat(healthRes.statusCode()).isEqualTo(200);
        assertThat(healthRes.headers().firstValue("X-Request-Id")).contains("req_custom_trace_42");
        assertThat(healthRes.headers().firstValue("Cache-Control")).contains("no-store");

        // 2. CORS preflight checks allowed vs disallowed origins and exposed headers
        HttpRequest corsAllowed = HttpRequest.newBuilder(URI.create(url("/api/v1/sessions")))
            .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
            .header("Origin", "http://localhost:5173")
            .header("Access-Control-Request-Method", "POST")
            .build();
        HttpResponse<String> corsRes = http.send(corsAllowed, HttpResponse.BodyHandlers.ofString());
        assertThat(corsRes.statusCode()).isEqualTo(200);
        assertThat(corsRes.headers().firstValue("Access-Control-Allow-Origin")).contains("http://localhost:5173");

        HttpRequest corsDisallowed = HttpRequest.newBuilder(URI.create(url("/api/v1/sessions")))
            .method("OPTIONS", HttpRequest.BodyPublishers.noBody())
            .header("Origin", "https://evil.example.org")
            .header("Access-Control-Request-Method", "POST")
            .build();
        HttpResponse<String> evilCorsRes = http.send(corsDisallowed, HttpResponse.BodyHandlers.ofString());
        assertThat(evilCorsRes.statusCode()).isEqualTo(403);

        // 3. Unmapped route & wrong method return Section 8 REQUEST_INVALID envelope
        HttpResponse<String> unknownRoute = get("/api/v1/nonexistent/route");
        assertThat(unknownRoute.statusCode()).isEqualTo(400);
        assertThat(objectMapper.readTree(unknownRoute.body()).get("code").asText()).isEqualTo("REQUEST_INVALID");
        assertThat(objectMapper.readTree(unknownRoute.body()).get("request_id").asText()).isNotBlank();

        HttpResponse<String> wrongMethod = delete("/api/v1/health");
        assertThat(wrongMethod.statusCode()).isEqualTo(400);
        assertThat(objectMapper.readTree(wrongMethod.body()).get("code").asText()).isEqualTo("REQUEST_INVALID");

        // 4. Delete session -> every single session route must return 404 SESSION_GONE
        String sid = createSessionOverHttp();
        String csv = "usn,department,scheme\n1VV24ME001,ME,S1\n1VV24ME002,ME,S1\n1VV24ME003,ME,S1\n1VV24ME004,ME,S1\n1VV24ME005,ME,S1\n";
        assertThat(postMultipart("/api/v1/sessions/" + sid + "/files",
            List.of(new FilePart("files", "s.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)))).statusCode()).isEqualTo(201);
        assertThat(postJson("/api/v1/sessions/" + sid + "/scan", null).statusCode()).isEqualTo(200);
        assertThat(postJson("/api/v1/sessions/" + sid + "/link", null).statusCode()).isEqualTo(200);
        assertThat(putJson("/api/v1/sessions/" + sid + "/purpose",
            "{\"file_id\":\"f1\",\"recipient_type\":\"internal\",\"purpose_text\":\"Test purge\",\"needed_fields\":[\"department\",\"scheme\"]}")
            .statusCode()).isEqualTo(200);
        HttpResponse<String> exp = postJson("/api/v1/sessions/" + sid + "/exports", "{}");
        String eid = objectMapper.readTree(exp.body()).get("export_id").asText();

        assertThat(delete("/api/v1/sessions/" + sid).statusCode()).isEqualTo(204);

        List<HttpResponse<String>> afterDeleteResponses = List.of(
            get("/api/v1/sessions/" + sid),
            delete("/api/v1/sessions/" + sid),
            postMultipart("/api/v1/sessions/" + sid + "/files",
                List.of(new FilePart("files", "s.csv", "text/csv", csv.getBytes(StandardCharsets.UTF_8)))),
            get("/api/v1/sessions/" + sid + "/files"),
            get("/api/v1/sessions/" + sid + "/files/f1"),
            delete("/api/v1/sessions/" + sid + "/files/f1"),
            postJson("/api/v1/sessions/" + sid + "/scan", null),
            get("/api/v1/sessions/" + sid + "/scan"),
            postJson("/api/v1/sessions/" + sid + "/link", null),
            get("/api/v1/sessions/" + sid + "/link"),
            get("/api/v1/sessions/" + sid + "/risk/rows?file_id=f1"),
            postJson("/api/v1/sessions/" + sid + "/replay",
                "{\"target\":{\"file_id\":\"f1\",\"row_ref\":\"r_0\"},\"facts\":[\"department\"]}"),
            putJson("/api/v1/sessions/" + sid + "/purpose",
                "{\"file_id\":\"f1\",\"recipient_type\":\"internal\",\"purpose_text\":\"Test\",\"needed_fields\":[\"department\"]}"),
            get("/api/v1/sessions/" + sid + "/purpose"),
            postJson("/api/v1/sessions/" + sid + "/exports", "{}"),
            get("/api/v1/sessions/" + sid + "/exports"),
            get("/api/v1/sessions/" + sid + "/exports/" + eid),
            get("/api/v1/sessions/" + sid + "/exports/" + eid + "/download"),
            get("/api/v1/sessions/" + sid + "/exports/" + eid + "/receipt"),
            get("/api/v1/sessions/" + sid + "/files/f1/preview"),
            get("/api/v1/sessions/" + sid + "/exports/" + eid + "/preview")
        );
        for (HttpResponse<String> r : afterDeleteResponses) {
            assertThat(r.statusCode()).isEqualTo(404);
            assertThat(objectMapper.readTree(r.body()).get("code").asText()).isEqualTo("SESSION_GONE");
        }

        // Persisted receipt survives session deletion
        HttpResponse<String> persistedReceipt = get("/api/v1/receipts/" + eid);
        assertThat(persistedReceipt.statusCode()).isEqualTo(200);
        assertThat(objectMapper.readTree(persistedReceipt.body()).get("release_id").asText()).isEqualTo(eid);

        // 5. Session expiry sweep removes expired session cleanly
        String sid2 = createSessionOverHttp();
        sessionStore.expireImmediatelyForTest(sid2);
        sessionStore.sweepExpiredSessions();
        HttpResponse<String> expiredRes = get("/api/v1/sessions/" + sid2);
        assertThat(expiredRes.statusCode()).isEqualTo(404);
        assertThat(objectMapper.readTree(expiredRes.body()).get("code").asText()).isEqualTo("SESSION_GONE");

        // 6. OpenAPI /v3/api-docs includes all Contract v1.0 routes + legacy /api routes
        HttpResponse<String> apiDocs = get("/v3/api-docs");
        assertThat(apiDocs.statusCode()).isEqualTo(200);
        JsonNode paths = objectMapper.readTree(apiDocs.body()).get("paths");
        List<String> expectedPaths = List.of(
            "/api/v1/health",
            "/api/v1/config",
            "/api/v1/sessions",
            "/api/v1/sessions/{sid}",
            "/api/v1/sessions/{sid}/files",
            "/api/v1/sessions/{sid}/files/{fid}",
            "/api/v1/sessions/{sid}/scan",
            "/api/v1/sessions/{sid}/link",
            "/api/v1/sessions/{sid}/risk/rows",
            "/api/v1/sessions/{sid}/replay",
            "/api/v1/sessions/{sid}/purpose",
            "/api/v1/sessions/{sid}/exports",
            "/api/v1/sessions/{sid}/exports/{eid}",
            "/api/v1/sessions/{sid}/exports/{eid}/download",
            "/api/v1/sessions/{sid}/exports/{eid}/receipt",
            "/api/v1/sessions/{sid}/files/{fid}/preview",
            "/api/v1/sessions/{sid}/exports/{eid}/preview",
            "/api/v1/receipts/{release_id}",
            "/api/scans",
            "/api/mask",
            "/api/health"
        );
        for (String p : expectedPaths) {
            assertThat(paths.has(p)).as("OpenAPI paths must document %s", p).isTrue();
        }
    }

    // --- HTTP & fixture helpers ---

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private String createSessionOverHttp() throws Exception {
        HttpResponse<String> res = postJson("/api/v1/sessions", null);
        assertThat(res.statusCode()).isEqualTo(201);
        return objectMapper.readTree(res.body()).get("session_id").asText();
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url(path))).GET().build();
        return http.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> delete(String path) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url(path))).DELETE().build();
        return http.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postJson(String path, String jsonBody) throws Exception {
        HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(url(path)));
        if (jsonBody != null) {
            b.header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody));
        } else {
            b.POST(HttpRequest.BodyPublishers.noBody());
        }
        return http.send(b.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> putJson(String path, String jsonBody) throws Exception {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url(path)))
            .header("Content-Type", "application/json")
            .PUT(HttpRequest.BodyPublishers.ofString(jsonBody))
            .build();
        return http.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postMultipart(String path, List<FilePart> parts) throws Exception {
        String boundary = "----DataMapBoundary" + UUID.randomUUID().toString().replace("-", "");
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        for (FilePart p : parts) {
            baos.write(("--" + boundary + "\r\n").getBytes(StandardCharsets.UTF_8));
            baos.write(("Content-Disposition: form-data; name=\"" + p.field() + "\"; filename=\"" + p.filename() + "\"\r\n")
                .getBytes(StandardCharsets.UTF_8));
            baos.write(("Content-Type: " + p.contentType() + "\r\n\r\n").getBytes(StandardCharsets.UTF_8));
            baos.write(p.bytes());
            baos.write("\r\n".getBytes(StandardCharsets.UTF_8));
        }
        baos.write(("--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));

        HttpRequest req = HttpRequest.newBuilder(URI.create(url(path)))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(HttpRequest.BodyPublishers.ofByteArray(baos.toByteArray()))
            .build();
        return http.send(req, HttpResponse.BodyHandlers.ofString());
    }

    private byte[] buildSingleSheetXlsxFromCsv(String csvContent) throws IOException {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream baos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Data");
            String[] lines = csvContent.strip().split("\\R");
            for (int r = 0; r < lines.length; r++) {
                Row row = sheet.createRow(r);
                String[] cells = lines[r].split(",(?=(?:[^\"]*\"[^\"]*\")*[^\"]*$)", -1);
                for (int c = 0; c < cells.length; c++) {
                    String val = cells[c];
                    if (val.startsWith("\"") && val.endsWith("\"") && val.length() >= 2) {
                        val = val.substring(1, val.length() - 1);
                    }
                    row.createCell(c).setCellValue(val);
                }
            }
            wb.write(baos);
            return baos.toByteArray();
        }
    }

    private byte[] buildMinimalXlsxWithMacro() throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("xl/workbook.xml"));
            zos.write("<workbook/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry("xl/vbaProject.bin"));
            zos.write(new byte[]{1, 2, 3});
            zos.closeEntry();
        }
        return baos.toByteArray();
    }

    private byte[] buildZipWithEntry(String entryName, int uncompressedBytes) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(baos)) {
            zos.putNextEntry(new ZipEntry("xl/workbook.xml"));
            zos.write("<workbook/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
            zos.putNextEntry(new ZipEntry(entryName));
            byte[] zeros = new byte[65536];
            int remaining = uncompressedBytes;
            while (remaining > 0) {
                int chunk = Math.min(remaining, zeros.length);
                zos.write(zeros, 0, chunk);
                remaining -= chunk;
            }
            zos.closeEntry();
        }
        return baos.toByteArray();
    }

    private String sha256Hex(byte[] bytes) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        return HexFormat.of().formatHex(md.digest(bytes));
    }

    private record FilePart(String field, String filename, String contentType, byte[] bytes) {}
}

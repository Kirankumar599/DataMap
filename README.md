# DataMap — Privacy Risk Discovery, Linkage & Safe Release Platform

DataMap is a privacy-first spreadsheet scanner and minimizer built with **Java 21 + Spring Boot 4.1.3** over a **pure Java analysis engine** (`datamap-engine`), paired with a React/TypeScript frontend (`frontend/`). It implements **API Contract v1.0** across all 25 `/api/v1/**` endpoints while preserving legacy `/api/health`, `/api/scans`, and `/api/mask` endpoints.

---

## 1. Architecture Overview

```
Datamap/
├── backend/
│   ├── pom.xml                           # Multi-module parent (Java 21, Spring Boot 4.1.3, JUnit 5)
│   ├── engine/                           # Module 1: PURE Java Engine (zero Spring/HTTP/JPA deps)
│   │   └── src/main/java/com/datamap/engine/
│   │       ├── checksum/                 # Verhoeff D5 dihedral checksum validator
│   │       ├── detector/                 # Aadhaar, PAN, Mobile, Email detectors
│   │       ├── header/                   # HeaderMatcher (token + Levenshtein)
│   │       ├── masker/                   # Masker utilities (last-4 / generic masking)
│   │       ├── scoring/                  # Sampler & ConfidenceScorer
│   │       └── v1/                       # Contract v1.0 pure Java engines:
│   │           ├── V1DetectionEngine     # 1 finding/col, roll_number/pan/scheme clues, remarks hits
│   │           ├── V1LinkageAndRiskEngine # Directional join-key coverage, QI sets, k-groups
│   │           ├── V1ReplayEngine        # Live step-by-step Replay filter funnel
│   │           └── V1MinimizerAndVerifierEngine # Purpose Lock, transforms, k-refinement, verify
│   └── api/                              # Module 2: Spring Boot REST API + SessionStore + Metadata JPA
│       └── src/main/java/com/datamap/
│           ├── config/                   # WebConfig (FRONTEND_ORIGIN CORS), OpenApiConfig
│           └── v1/                       # Contract v1.0 controllers, services, filters, storage, JPA
├── docs/
│   ├── API_CONTRACT_V1.md                # Endpoint & error envelope summary
│   └── openapi.yaml                      # Exported OpenAPI 3.1 spec matching live /v3/api-docs.yaml
└── samples/
    ├── generate_synthetic_data.py        # Reproducible synthetic golden dataset generator
    ├── admissions.csv                    # f1: 400 rows x 10 cols
    ├── scholarships.csv                  # f2: 240 rows x 6 cols
    ├── placements.csv                    # f3: 120 rows x 10 cols
    ├── ground_truth.csv                  # 26 column expected findings
    └── ground_truth.json                 # Expected linkage, Replay T1 (400->70->24->4->1), risk metrics
```

### Dependency Rule
`datamap-api ---> datamap-engine` (pure Java with zero Spring/Servlet/JPA imports in `engine/`).

---

## 2. Privacy & Security Safeguards (SP-1 – SP-7)

- **SP-1 No Raw Values on Disk or in Database:** `spring.servlet.multipart.file-size-threshold=15MB` keeps uploads (`<=10 MB`) in memory only. `SessionStore` holds parsed tables exclusively in volatile RAM (`purgeAll()` zeroes byte arrays and clears rows on `DELETE /api/v1/sessions/{sid}` or 30-minute sliding expiry). PostgreSQL stores only metadata-only `release_receipts` (plus legacy scan summary metrics).
- **SP-2 No Raw Values in Logs or Errors:** HTTP request body logging, multipart debug logging, and Hibernate SQL parameter logging are disabled; exception messages never echo spreadsheet cell contents.
- **SP-3 Formula Injection Neutralization:** String cells starting with `=`, `+`, `-`, `@`, `\t`, or `\r` are prefixed with `'` on CSV export while numeric columns stay untouched.
- **SP-4 Strict Upload Validation:** Verifies actual UTF-8 CSV content and ZIP/OOXML structure, rejects `.xlsm` / `vbaProject.bin` macros, enforces zip-bomb uncompressed bounds, and caps files at 3 files, 10 MB, 200,000 rows, and 100 columns.
- **SP-7 Source Integrity & Honest Receipts:** Source SHA-256 is verified unchanged after export (`source.unchanged_after_export: true`), and every receipt lists both `tests_run` and `tests_not_run` with the explicit disclaimer: *"Results are tested estimates, not proof of anonymity."*

---

## 3. Running & Testing

### Regenerate Synthetic Golden Datasets
```powershell
python samples/generate_synthetic_data.py
```

### Run Full Backend Test Suite (74 Tests)
```powershell
cd backend
.\mvnw.cmd clean test
```
Runs **38** pure engine tests (`datamap-engine`) + **36** integration, benchmark, OpenAPI, `show_quasi_identifier_values=false`, and live-server SP-1..SP-7 privacy canary tests (`datamap-api`).

### Package & Run Executable JAR (Requires Java 21+)
```powershell
cd backend
.\mvnw.cmd package -DskipTests
java -jar api/target/datamap-0.0.1-SNAPSHOT.jar --spring.profiles.active=demo
```

Or with PostgreSQL configured via environment variables:
- `SPRING_DATASOURCE_URL` (default `jdbc:postgresql://localhost:5432/datamap`)
- `SPRING_DATASOURCE_USERNAME` (default `postgres`)
- `SPRING_DATASOURCE_PASSWORD` (default `postgres`)
- `FRONTEND_ORIGIN` (default `http://localhost:5173,http://localhost:3000,http://127.0.0.1:5173`)
- `DATAMAP_PRIVACY_SHOW_QUASI_IDENTIFIER_VALUES` (default `true`; maps via `datamap.privacy.show-quasi-identifier-values`)

OpenAPI / Swagger UI: `http://localhost:8080/swagger-ui.html` (and `/v3/api-docs`). See [docs/API_CONTRACT_V1.md](docs/API_CONTRACT_V1.md) and [docs/openapi.yaml](docs/openapi.yaml) for the complete `/api/v1/**` contract.

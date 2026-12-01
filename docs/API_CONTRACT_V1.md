# DataMap v1 API Contract (Frozen for Frontend ↔ Backend Integration)

Base URL: `/api/v1` (existing `/api/health`, `/api/scans`, `/api/mask` remain intact for backward compatibility).

All uploaded raw files live only in short-lived temporary session storage and are deleted on session completion or expiry. PostgreSQL stores **metadata, hashes, findings metadata, and Release Receipts only** — never raw spreadsheet cell values.

---

## Endpoints Summary

| Method | Endpoint | Pillar | Purpose |
|---|---|---|---|
| `GET` | `/api/v1/health` | — | Health check |
| `POST` | `/api/v1/scans` | 1 | Upload 2–3 CSV/single-sheet XLSX files (`≤10 MB`, `≤50,000 rows`), compute SHA-256 hashes, create session |
| `GET` | `/api/v1/scans/{id}` | 1 | Session status, expiry, uploaded file metadata |
| `GET` | `/api/v1/scans/{id}/findings` | 1 | Direct PII, misleading-header flags, USN branch/year clues, free-text remarks hits (masked previews only) |
| `GET` | `/api/v1/scans/{id}/linkage` | 2 | Candidate join keys with `matchedCount`, `leftDistinctCount`, `rightDistinctCount`, `coverageForward`, `coverageReverse`, `jaccard`, `direction`, `status` |
| `POST` | `/api/v1/scans/{id}/linkage/confirm` | 2 | Confirm or reject `NEEDS_REVIEW` links |
| `POST` | `/api/v1/scans/{id}/replay` | 2 | Uniqueness metrics, smallest equivalence group, and live step-by-step Replay filter counts |
| `POST` | `/api/v1/scans/{id}/purpose` | 3 | Submit recipient, purpose template, approved release fields, and sensitive-scheme review decision |
| `POST` | `/api/v1/scans/{id}/release` | 4 | Transform (remove, mask, amount bands, `k=5` suppression), export formula-neutralised CSV, run post-release re-test, create Release Receipt |
| `GET` | `/api/v1/releases/{id}` | 4 | Release summary + before/after verification results |
| `GET` | `/api/v1/releases/{id}/download` | 4 | Download protected CSV (`text/csv`) |
| `GET` | `/api/v1/releases/{id}/receipt` | 4 | 1-page metadata-only Release Receipt |
| `DELETE` | `/api/v1/scans/{id}` | Sec | Delete temporary session files immediately |

---

## Key Rules Enforced Across All Endpoints

1. **Multi-file limits:** 2–3 files per scan session, CSV or single-sheet XLSX only (no `.xls`, multi-sheet workbooks, PDF, or Word), `≤10 MB` and `≤50,000 rows` per file.
2. **No raw PII in UI previews, logs, or PostgreSQL:** `maskedSamples` only (e.g. `XXXX-XXXX-1234`, `98XXXXXX10`).
3. **Directional linkage:** Never return a bare percentage. Every link returns numerator, both denominators, forward/reverse coverage, Jaccard, direction, and status (`STRONG_CANDIDATE`, `NEEDS_REVIEW`, `WEAK`).
4. **Live Replay counts:** Computed dynamically from real filters on the reference dataset (`synthetic_admissions.csv`), never hardcoded.
5. **Formula-injection safety:** Exported CSV cells starting with `=`, `+`, `-`, or `@` are neutralised; original uploaded files are never modified.
6. **Honest Receipt:** `ReleaseReceipt` always lists `testsPerformed`, `testsNotPerformed`, `suppressionTargetK: 5` (noted as target, not an anonymity guarantee), and `verdict` (`PASSED_TESTED_SCENARIOS` or `NEEDS_CHANGES`).

See `frontend/src/types/v1.ts` for exact TypeScript request/response schemas and `frontend/src/services/mockV1.ts` for mock payloads used by Frontend while Backend endpoints are implemented.

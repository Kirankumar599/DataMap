package com.datamap.v1.persistence;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * Metadata-only Release Receipt entity persisted in PostgreSQL.
 * Never stores raw spreadsheet cell values.
 */
@Entity
@Table(name = "release_receipts")
public class ReleaseReceiptEntity {

    @Id
    @Column(name = "release_id", nullable = false, length = 64)
    private String releaseId;

    @Column(name = "session_id", nullable = false, length = 64)
    private String sessionId;

    @Column(name = "verdict", nullable = false, length = 40)
    private String verdict;

    @Column(name = "output_sha256", nullable = false, length = 128)
    private String outputSha256;

    @Column(name = "receipt_json", nullable = false, columnDefinition = "TEXT")
    private String receiptJson;

    @Column(name = "receipt_html", nullable = false, columnDefinition = "TEXT")
    private String receiptHtml;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    public ReleaseReceiptEntity() {}

    public ReleaseReceiptEntity(
        String releaseId,
        String sessionId,
        String verdict,
        String outputSha256,
        String receiptJson,
        String receiptHtml,
        Instant createdAt
    ) {
        this.releaseId = releaseId;
        this.sessionId = sessionId;
        this.verdict = verdict;
        this.outputSha256 = outputSha256;
        this.receiptJson = receiptJson;
        this.receiptHtml = receiptHtml;
        this.createdAt = createdAt;
    }

    public String getReleaseId() { return releaseId; }
    public String getSessionId() { return sessionId; }
    public String getVerdict() { return verdict; }
    public String getOutputSha256() { return outputSha256; }
    public String getReceiptJson() { return receiptJson; }
    public String getReceiptHtml() { return receiptHtml; }
    public Instant getCreatedAt() { return createdAt; }
}

package com.datamap.v1.persistence;

import com.datamap.v1.dto.V1Dtos;
import tools.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.Optional;

/**
 * Metadata-only repository abstraction with clean no-PostgreSQL fallback.
 */
@Component
public class MetadataRepository {

    private static final Logger log = LoggerFactory.getLogger(MetadataRepository.class);

    private final ReleaseReceiptJpaRepository jpaRepository;
    private final ObjectMapper objectMapper;
    private final boolean enabled;
    private volatile boolean degraded = false;

    public MetadataRepository(
        @Autowired(required = false) ReleaseReceiptJpaRepository jpaRepository,
        ObjectMapper objectMapper,
        @Value("${datamap.persistence.enabled:true}") boolean enabled
    ) {
        this.jpaRepository = jpaRepository;
        this.objectMapper = objectMapper;
        this.enabled = enabled && jpaRepository != null;
    }

    public String getPersistenceStatus() {
        if (!enabled) {
            return "DISABLED";
        }
        return degraded ? "DEGRADED" : "ENABLED";
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void saveReceipt(String sessionId, V1Dtos.ReleaseReceiptResponse receipt, String receiptHtml) {
        if (!enabled) {
            return;
        }
        try {
            String json = objectMapper.writeValueAsString(receipt);
            ReleaseReceiptEntity entity = new ReleaseReceiptEntity(
                receipt.releaseId(),
                sessionId,
                receipt.verdict(),
                receipt.export().sha256(),
                json,
                receiptHtml,
                Instant.now()
            );
            jpaRepository.save(entity);
            degraded = false;
        } catch (Exception e) {
            degraded = true;
            log.warn("Failed to persist metadata-only receipt {}: {}", receipt.releaseId(), e.getMessage());
        }
    }

    public Optional<StoredPersistedReceipt> findReceipt(String releaseId) {
        if (!enabled) {
            return Optional.empty();
        }
        try {
            return jpaRepository.findById(releaseId).map(entity -> {
                try {
                    V1Dtos.ReleaseReceiptResponse dto = objectMapper.readValue(
                        entity.getReceiptJson(),
                        V1Dtos.ReleaseReceiptResponse.class
                    );
                    return new StoredPersistedReceipt(dto, entity.getReceiptHtml());
                } catch (Exception ex) {
                    throw new IllegalStateException("Corrupt receipt metadata", ex);
                }
            });
        } catch (Exception e) {
            degraded = true;
            log.warn("Failed to read receipt {}: {}", releaseId, e.getMessage());
            return Optional.empty();
        }
    }

    public record StoredPersistedReceipt(V1Dtos.ReleaseReceiptResponse json, String html) {}
}

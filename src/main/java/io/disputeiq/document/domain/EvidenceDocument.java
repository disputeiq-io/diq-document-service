package io.disputeiq.document.domain;

import io.disputeiq.platform.tenancy.TenantId;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Immutable domain entity storing redacted OCR evidence text and structured IDP metadata. */
public record EvidenceDocument(
        UUID id,
        TenantId tenantId,
        UUID caseId,
        String idempotencyKey,
        DocumentType documentType,
        String fileName,
        String objectKey,
        String redactedText,
        int maskedPanCount,
        int piiRedactedCount,
        Map<String, String> extractedFields,
        Instant createdAt) {

    public EvidenceDocument {
        Objects.requireNonNull(id, "id must not be null");
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(caseId, "caseId must not be null");
        Objects.requireNonNull(idempotencyKey, "idempotencyKey must not be null");
        Objects.requireNonNull(documentType, "documentType must not be null");
        Objects.requireNonNull(fileName, "fileName must not be null");
        Objects.requireNonNull(objectKey, "objectKey must not be null");
        Objects.requireNonNull(redactedText, "redactedText must not be null");
        Objects.requireNonNull(createdAt, "createdAt must not be null");
        extractedFields = extractedFields == null ? Map.of() : Map.copyOf(extractedFields);
    }
}

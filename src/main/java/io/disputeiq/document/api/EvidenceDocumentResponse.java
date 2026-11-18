package io.disputeiq.document.api;

import io.disputeiq.document.domain.DocumentType;
import io.disputeiq.document.domain.EvidenceDocument;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** Tenant-scoped redacted evidence representation returned to API callers. */
public record EvidenceDocumentResponse(
        UUID id,
        UUID tenantId,
        UUID caseId,
        DocumentType documentType,
        String fileName,
        String objectKey,
        String redactedText,
        int maskedPanCount,
        int piiRedactedCount,
        Map<String, String> extractedFields,
        Instant createdAt) {

    public static EvidenceDocumentResponse fromDomain(EvidenceDocument document) {
        return new EvidenceDocumentResponse(
                document.id(),
                document.tenantId().value(),
                document.caseId(),
                document.documentType(),
                document.fileName(),
                document.objectKey(),
                document.redactedText(),
                document.maskedPanCount(),
                document.piiRedactedCount(),
                document.extractedFields(),
                document.createdAt());
    }
}

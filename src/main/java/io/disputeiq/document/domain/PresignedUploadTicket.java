package io.disputeiq.document.domain;

import io.disputeiq.platform.tenancy.TenantId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Short-lived tenant-scoped upload ticket representing an S3-compatible object slot. */
public record PresignedUploadTicket(
        UUID documentId,
        TenantId tenantId,
        UUID caseId,
        DocumentType documentType,
        String fileName,
        String objectKey,
        String uploadUrl,
        Instant expiresAt) {

    public PresignedUploadTicket {
        Objects.requireNonNull(documentId, "documentId must not be null");
        Objects.requireNonNull(tenantId, "tenantId must not be null");
        Objects.requireNonNull(caseId, "caseId must not be null");
        Objects.requireNonNull(documentType, "documentType must not be null");
        Objects.requireNonNull(fileName, "fileName must not be null");
        Objects.requireNonNull(objectKey, "objectKey must not be null");
        Objects.requireNonNull(uploadUrl, "uploadUrl must not be null");
        Objects.requireNonNull(expiresAt, "expiresAt must not be null");
    }
}

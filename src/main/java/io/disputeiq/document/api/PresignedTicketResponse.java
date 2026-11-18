package io.disputeiq.document.api;

import io.disputeiq.document.domain.DocumentType;
import io.disputeiq.document.domain.PresignedUploadTicket;
import java.time.Instant;
import java.util.UUID;

/** Presigned upload slot response returned by {@code POST /api/v1/documents/presign}. */
public record PresignedTicketResponse(
        UUID documentId,
        UUID tenantId,
        UUID caseId,
        DocumentType documentType,
        String fileName,
        String objectKey,
        String uploadUrl,
        Instant expiresAt) {

    public static PresignedTicketResponse fromDomain(PresignedUploadTicket ticket) {
        return new PresignedTicketResponse(
                ticket.documentId(),
                ticket.tenantId().value(),
                ticket.caseId(),
                ticket.documentType(),
                ticket.fileName(),
                ticket.objectKey(),
                ticket.uploadUrl(),
                ticket.expiresAt());
    }
}

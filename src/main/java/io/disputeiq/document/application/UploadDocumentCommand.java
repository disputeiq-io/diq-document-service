package io.disputeiq.document.application;

import io.disputeiq.document.domain.DocumentType;
import java.util.Objects;
import java.util.UUID;

/** Command to decode a base64-uploaded evidence file, redact PII, and extract structured fields. */
public record UploadDocumentCommand(
        UUID caseId,
        DocumentType documentType,
        String fileName,
        String contentType,
        String objectKey,
        String contentBase64) {

    public UploadDocumentCommand {
        Objects.requireNonNull(caseId, "caseId must not be null");
        Objects.requireNonNull(documentType, "documentType must not be null");
        Objects.requireNonNull(fileName, "fileName must not be null");
        Objects.requireNonNull(contentBase64, "contentBase64 must not be null");
    }
}

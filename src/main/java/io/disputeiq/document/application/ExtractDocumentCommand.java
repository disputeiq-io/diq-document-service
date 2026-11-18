package io.disputeiq.document.application;

import io.disputeiq.document.domain.DocumentType;
import java.util.Objects;
import java.util.UUID;

/** Command to redact and extract structured IDP evidence for a dispute case. */
public record ExtractDocumentCommand(
        UUID caseId, DocumentType documentType, String fileName, String objectKey, String rawText) {

    public ExtractDocumentCommand {
        Objects.requireNonNull(caseId, "caseId must not be null");
        Objects.requireNonNull(documentType, "documentType must not be null");
        Objects.requireNonNull(fileName, "fileName must not be null");
        Objects.requireNonNull(rawText, "rawText must not be null");
    }
}

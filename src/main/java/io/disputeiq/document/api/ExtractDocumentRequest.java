package io.disputeiq.document.api;

import io.disputeiq.document.domain.DocumentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Request payload for PII redaction and structured IDP evidence extraction. */
public record ExtractDocumentRequest(
        @NotNull UUID caseId,
        @NotNull DocumentType documentType,
        @NotBlank String fileName,
        String objectKey,
        @NotBlank String rawText) {}

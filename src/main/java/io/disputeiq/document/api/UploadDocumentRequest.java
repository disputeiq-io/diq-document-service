package io.disputeiq.document.api;

import io.disputeiq.document.domain.DocumentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Request payload to upload a base64-encoded evidence file for PAN/PII-safe extraction. */
public record UploadDocumentRequest(
        @NotNull UUID caseId,
        @NotNull DocumentType documentType,
        @NotBlank String fileName,
        String contentType,
        String objectKey,
        @NotBlank String contentBase64) {}

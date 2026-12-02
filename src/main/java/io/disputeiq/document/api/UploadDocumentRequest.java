package io.disputeiq.document.api;

import io.disputeiq.document.domain.DocumentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Request payload to upload a base64-encoded evidence file for PAN/PII-safe extraction. */
public record UploadDocumentRequest(
        @NotNull UUID caseId,
        @NotNull DocumentType documentType,
        @NotBlank @Size(max = 255) String fileName,
        String contentType,
        @Size(max = 512) String objectKey,
        @NotBlank String contentBase64) {}

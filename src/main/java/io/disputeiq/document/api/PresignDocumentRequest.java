package io.disputeiq.document.api;

import io.disputeiq.document.domain.DocumentType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/** Request payload to issue a short-lived upload ticket for dispute evidence. */
public record PresignDocumentRequest(
        @NotNull UUID caseId, @NotNull DocumentType documentType, @NotBlank String fileName) {}

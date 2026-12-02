package io.disputeiq.document.application;

import io.disputeiq.document.domain.DocumentType;
import io.disputeiq.document.domain.EvidenceDocument;
import io.disputeiq.document.domain.EvidenceDocumentRepository;
import io.disputeiq.document.domain.PresignedUploadTicket;
import io.disputeiq.platform.tenancy.TenantContext;
import io.disputeiq.platform.tenancy.TenantId;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/** Application service managing presigned evidence slots and PII-safe IDP extraction. */
public class EvidenceDocumentUseCase {

    private final EvidenceDocumentRepository repository;
    private final StructuredDocumentExtractor extractor;
    private final Clock clock;

    public EvidenceDocumentUseCase(
            EvidenceDocumentRepository repository,
            StructuredDocumentExtractor extractor,
            Clock clock) {
        this.repository = Objects.requireNonNull(repository, "repository must not be null");
        this.extractor = Objects.requireNonNull(extractor, "extractor must not be null");
        this.clock = Objects.requireNonNull(clock, "clock must not be null");
    }

    public PresignedUploadTicket createPresignedTicket(
            UUID caseId, DocumentType documentType, String fileName) {
        Objects.requireNonNull(caseId, "caseId must not be null");
        Objects.requireNonNull(documentType, "documentType must not be null");
        TenantId tenantId = TenantContext.require();
        String safeFile = sanitizeFileName(fileName);
        UUID documentId = UUID.randomUUID();
        String objectKey =
                "tenants/" + tenantId + "/cases/" + caseId + "/" + documentId + "-" + safeFile;
        String uploadUrl =
                "http://localhost:8083/api/v1/documents/uploads/" + documentId + "/" + safeFile;
        Instant expiresAt = clock.instant().plusSeconds(900);
        return new PresignedUploadTicket(
                documentId,
                tenantId,
                caseId,
                documentType,
                safeFile,
                objectKey,
                uploadUrl,
                expiresAt);
    }

    public ExtractOutcome uploadAndExtract(UploadDocumentCommand command, String idempotencyKey) {
        Objects.requireNonNull(command, "command must not be null");
        String decodedText =
                EvidenceFileTextDecoder.decodeText(
                        command.fileName(), command.contentType(), command.contentBase64());
        return extractAndStore(
                new ExtractDocumentCommand(
                        command.caseId(),
                        command.documentType(),
                        command.fileName(),
                        command.objectKey(),
                        decodedText),
                idempotencyKey);
    }

    public ExtractOutcome extractAndStore(ExtractDocumentCommand command, String idempotencyKey) {
        Objects.requireNonNull(command, "command must not be null");
        TenantId tenantId = TenantContext.require();
        String effectiveKey =
                (idempotencyKey == null || idempotencyKey.isBlank())
                        ? sha256Short(
                                command.caseId()
                                        + "|"
                                        + command.documentType()
                                        + "|"
                                        + command.fileName().strip()
                                        + "|"
                                        + command.rawText().strip())
                        : idempotencyKey.strip();

        String safeFile = sanitizeFileName(command.fileName());
        String validatedObjectKey = validateObjectKey(tenantId, command.objectKey());
        StructuredDocumentExtractor.ExtractionOutcome extraction =
                extractor.extract(command.rawText());

        Optional<EvidenceDocument> existing =
                repository.findByIdempotencyKey(tenantId, effectiveKey);
        if (existing.isPresent()) {
            EvidenceDocument found = existing.get();
            if (!matchesCommand(found, command, safeFile, extraction.redactedText())) {
                throw new DocumentIdempotencyConflictException(effectiveKey);
            }
            return new ExtractOutcome(found, true);
        }

        UUID documentId = UUID.randomUUID();
        String objectKey =
                validatedObjectKey != null
                        ? validatedObjectKey
                        : "tenants/"
                                + tenantId
                                + "/cases/"
                                + command.caseId()
                                + "/"
                                + documentId
                                + "-"
                                + safeFile;

        EvidenceDocument document =
                new EvidenceDocument(
                        documentId,
                        tenantId,
                        command.caseId(),
                        effectiveKey,
                        command.documentType(),
                        safeFile,
                        objectKey,
                        extraction.redactedText(),
                        extraction.maskedPanCount(),
                        extraction.piiRedactedCount(),
                        extraction.extractedFields(),
                        clock.instant());
        return new ExtractOutcome(repository.save(document), false);
    }

    public List<EvidenceDocument> listForCurrentTenant(UUID caseId) {
        TenantId tenantId = TenantContext.require();
        return caseId == null
                ? repository.findByTenantId(tenantId)
                : repository.findByCaseId(tenantId, caseId);
    }

    public EvidenceDocument getById(UUID documentId) {
        Objects.requireNonNull(documentId, "documentId must not be null");
        return repository
                .findById(TenantContext.require(), documentId)
                .orElseThrow(() -> new DocumentNotFoundException(documentId));
    }

    private static boolean matchesCommand(
            EvidenceDocument existing,
            ExtractDocumentCommand command,
            String safeFile,
            String redactedText) {
        return existing.caseId().equals(command.caseId())
                && existing.documentType() == command.documentType()
                && existing.fileName().equals(safeFile)
                && existing.redactedText().equals(redactedText);
    }

    private static String validateObjectKey(TenantId tenantId, String requestedObjectKey) {
        if (requestedObjectKey == null || requestedObjectKey.isBlank()) {
            return null;
        }
        String stripped = requestedObjectKey.strip();
        String expectedPrefix = "tenants/" + tenantId + "/";
        if (stripped.length() > 512
                || !stripped.startsWith(expectedPrefix)
                || stripped.indexOf('\\') >= 0
                || stripped.contains("//")
                || containsControlOrTraversalSegment(stripped)) {
            throw new InvalidDocumentUploadException(
                    "objectKey must belong to the active tenant namespace");
        }
        return stripped;
    }

    private static boolean containsControlOrTraversalSegment(String objectKey) {
        for (int i = 0; i < objectKey.length(); i++) {
            char c = objectKey.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return true;
            }
        }
        for (String segment : objectKey.split("/", -1)) {
            if (".".equals(segment) || "..".equals(segment)) {
                return true;
            }
        }
        return false;
    }

    private static String sanitizeFileName(String fileName) {
        String cleaned =
                fileName == null
                        ? "evidence.txt"
                        : fileName.strip().replaceAll("[^A-Za-z0-9._-]", "_");
        return cleaned.isBlank() ? "evidence.txt" : cleaned;
    }

    private static String sha256Short(String input) {
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256")
                            .digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 32);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public record ExtractOutcome(EvidenceDocument document, boolean replayed) {}
}

package io.disputeiq.document.api;

import io.disputeiq.document.application.EvidenceDocumentUseCase;
import io.disputeiq.document.application.ExtractDocumentCommand;
import io.disputeiq.document.application.UploadDocumentCommand;
import io.disputeiq.platform.web.CorrelationHeaders;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** REST endpoints for presigned evidence upload tickets and PAN/PII-safe IDP extraction. */
@RestController
@RequestMapping("/api/v1/documents")
public class DocumentController {

    private final EvidenceDocumentUseCase documentUseCase;

    public DocumentController(EvidenceDocumentUseCase documentUseCase) {
        this.documentUseCase = documentUseCase;
    }

    @PostMapping("/presign")
    public ResponseEntity<PresignedTicketResponse> presign(
            @Valid @RequestBody PresignDocumentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(
                        PresignedTicketResponse.fromDomain(
                                documentUseCase.createPresignedTicket(
                                        request.caseId(),
                                        request.documentType(),
                                        request.fileName())));
    }

    @PostMapping("/upload")
    public ResponseEntity<EvidenceDocumentResponse> upload(
            @Valid @RequestBody UploadDocumentRequest request,
            @RequestHeader(value = CorrelationHeaders.IDEMPOTENCY_KEY, required = false)
                    String idempotencyKey) {
        UploadDocumentCommand command =
                new UploadDocumentCommand(
                        request.caseId(),
                        request.documentType(),
                        request.fileName(),
                        request.contentType(),
                        request.objectKey(),
                        request.contentBase64());
        EvidenceDocumentUseCase.ExtractOutcome outcome =
                documentUseCase.uploadAndExtract(command, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(
                        CorrelationHeaders.IDEMPOTENT_REPLAYED,
                        Boolean.toString(outcome.replayed()))
                .body(EvidenceDocumentResponse.fromDomain(outcome.document()));
    }

    @PostMapping("/extract")
    public ResponseEntity<EvidenceDocumentResponse> extract(
            @Valid @RequestBody ExtractDocumentRequest request,
            @RequestHeader(value = CorrelationHeaders.IDEMPOTENCY_KEY, required = false)
                    String idempotencyKey) {
        ExtractDocumentCommand command =
                new ExtractDocumentCommand(
                        request.caseId(),
                        request.documentType(),
                        request.fileName(),
                        request.objectKey(),
                        request.rawText());
        EvidenceDocumentUseCase.ExtractOutcome outcome =
                documentUseCase.extractAndStore(command, idempotencyKey);
        return ResponseEntity.status(HttpStatus.CREATED)
                .header(
                        CorrelationHeaders.IDEMPOTENT_REPLAYED,
                        Boolean.toString(outcome.replayed()))
                .body(EvidenceDocumentResponse.fromDomain(outcome.document()));
    }

    @GetMapping
    public EvidenceDocumentListResponse list(@RequestParam(required = false) UUID caseId) {
        List<EvidenceDocumentResponse> items =
                documentUseCase.listForCurrentTenant(caseId).stream()
                        .map(EvidenceDocumentResponse::fromDomain)
                        .toList();
        return new EvidenceDocumentListResponse(items);
    }

    @GetMapping("/{documentId}")
    public EvidenceDocumentResponse getById(@PathVariable UUID documentId) {
        return EvidenceDocumentResponse.fromDomain(documentUseCase.getById(documentId));
    }
}

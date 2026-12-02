package io.disputeiq.document;

import static org.assertj.core.api.Assertions.assertThat;

import io.disputeiq.document.api.EvidenceDocumentListResponse;
import io.disputeiq.document.api.EvidenceDocumentResponse;
import io.disputeiq.document.api.ExtractDocumentRequest;
import io.disputeiq.document.api.PresignDocumentRequest;
import io.disputeiq.document.api.PresignedTicketResponse;
import io.disputeiq.document.api.UploadDocumentRequest;
import io.disputeiq.document.application.EvidenceFileTextDecoder;
import io.disputeiq.document.domain.DocumentType;
import io.disputeiq.platform.tenancy.TenantId;
import io.disputeiq.platform.web.CorrelationHeaders;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class DocumentControllerIntegrationTest {

    @Autowired private TestRestTemplate restTemplate;
    @Autowired private JdbcClient jdbcClient;

    @Test
    void presignsRedactsExtractsRecordsOutboxAndIsolatesTenants() {
        TenantId alpha = TenantId.random();
        TenantId beta = TenantId.random();
        UUID caseId = UUID.randomUUID();

        ResponseEntity<PresignedTicketResponse> ticket =
                restTemplate.exchange(
                        "/api/v1/documents/presign",
                        HttpMethod.POST,
                        withTenant(
                                alpha,
                                null,
                                new PresignDocumentRequest(
                                        caseId, DocumentType.RECEIPT, "cloudscale receipt.pdf")),
                        PresignedTicketResponse.class);
        assertThat(ticket.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(ticket.getBody()).isNotNull();
        assertThat(ticket.getBody().objectKey()).contains("tenants/" + alpha + "/cases/" + caseId);

        String rawReceipt =
                """
                Merchant: CloudScale Hosting Inc.
                Order ID: ORD-88412
                Tracking: TRK-USPS-994120
                Total: $485.00 USD
                Card: 4111-1111-1111-1111
                Contact: buyer@example.com | (415) 555-0199
                """;
        ExtractDocumentRequest extractReq =
                new ExtractDocumentRequest(
                        caseId,
                        DocumentType.RECEIPT,
                        "cloudscale-receipt.txt",
                        ticket.getBody().objectKey(),
                        rawReceipt);

        ResponseEntity<EvidenceDocumentResponse> extracted =
                restTemplate.exchange(
                        "/api/v1/documents/extract",
                        HttpMethod.POST,
                        withTenant(alpha, "doc-idem-1", extractReq),
                        EvidenceDocumentResponse.class);
        assertThat(extracted.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(extracted.getHeaders().getFirst(CorrelationHeaders.IDEMPOTENT_REPLAYED))
                .isEqualTo("false");
        assertThat(extracted.getBody()).isNotNull();
        UUID docId = extracted.getBody().id();
        assertThat(extracted.getBody().maskedPanCount()).isEqualTo(1);
        assertThat(extracted.getBody().piiRedactedCount()).isEqualTo(2);
        assertThat(extracted.getBody().redactedText())
                .contains("****-****-****-1111")
                .contains("[REDACTED_EMAIL]")
                .contains("[REDACTED_PHONE]")
                .doesNotContain("4111-1111-1111-1111")
                .doesNotContain("buyer@example.com");
        assertThat(extracted.getBody().extractedFields())
                .containsEntry("merchant", "CloudScale Hosting Inc.")
                .containsEntry("amount", "485.00")
                .containsEntry("currency", "USD")
                .containsEntry("orderId", "ORD-88412")
                .containsEntry("trackingNumber", "TRK-USPS-994120")
                .containsEntry("maskedPan", "****-****-****-1111");

        Integer outboxCount =
                jdbcClient
                        .sql(
                                "SELECT COUNT(*) FROM outbox_event WHERE tenant_id = :tenantId AND aggregate_id = :caseId AND topic = 'document.evidence.extracted.v1'")
                        .param("tenantId", alpha.value())
                        .param("caseId", caseId.toString())
                        .query(Integer.class)
                        .single();
        assertThat(outboxCount).isEqualTo(1);

        ResponseEntity<EvidenceDocumentResponse> replayed =
                restTemplate.exchange(
                        "/api/v1/documents/extract",
                        HttpMethod.POST,
                        withTenant(alpha, "doc-idem-1", extractReq),
                        EvidenceDocumentResponse.class);
        assertThat(replayed.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(replayed.getHeaders().getFirst(CorrelationHeaders.IDEMPOTENT_REPLAYED))
                .isEqualTo("true");
        assertThat(replayed.getBody()).isNotNull();
        assertThat(replayed.getBody().id()).isEqualTo(docId);

        ExtractDocumentRequest mutated =
                new ExtractDocumentRequest(
                        caseId,
                        DocumentType.RECEIPT,
                        "cloudscale-receipt.txt",
                        null,
                        "Merchant: Different Store\nTotal: 19.99 USD");
        ResponseEntity<ProblemDetail> mismatch =
                restTemplate.exchange(
                        "/api/v1/documents/extract",
                        HttpMethod.POST,
                        withTenant(alpha, "doc-idem-1", mutated),
                        ProblemDetail.class);
        assertThat(mismatch.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);

        ResponseEntity<EvidenceDocumentListResponse> alphaList =
                restTemplate.exchange(
                        "/api/v1/documents?caseId=" + caseId,
                        HttpMethod.GET,
                        withTenant(alpha, null, null),
                        EvidenceDocumentListResponse.class);
        assertThat(alphaList.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(alphaList.getBody()).isNotNull();
        assertThat(alphaList.getBody().items()).hasSize(1);

        ResponseEntity<EvidenceDocumentResponse> alphaSingle =
                restTemplate.exchange(
                        "/api/v1/documents/" + docId,
                        HttpMethod.GET,
                        withTenant(alpha, null, null),
                        EvidenceDocumentResponse.class);
        assertThat(alphaSingle.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<EvidenceDocumentListResponse> betaList =
                restTemplate.exchange(
                        "/api/v1/documents",
                        HttpMethod.GET,
                        withTenant(beta, null, null),
                        EvidenceDocumentListResponse.class);
        assertThat(betaList.getBody()).isNotNull();
        assertThat(betaList.getBody().items()).isEmpty();

        ResponseEntity<ProblemDetail> betaFetch =
                restTemplate.exchange(
                        "/api/v1/documents/" + docId,
                        HttpMethod.GET,
                        withTenant(beta, null, null),
                        ProblemDetail.class);
        assertThat(betaFetch.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void rejectsMissingTenantAndInvalidPayloads() {
        ResponseEntity<ProblemDetail> missingTenant =
                restTemplate.getForEntity("/api/v1/documents", ProblemDetail.class);
        assertThat(missingTenant.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        HttpHeaders badHeaders = new HttpHeaders();
        badHeaders.set(CorrelationHeaders.TENANT_ID, "invalid-uuid");
        ResponseEntity<ProblemDetail> badTenant =
                restTemplate.exchange(
                        "/api/v1/documents",
                        HttpMethod.GET,
                        new HttpEntity<>(badHeaders),
                        ProblemDetail.class);
        assertThat(badTenant.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        TenantId tenant = TenantId.random();
        ResponseEntity<ProblemDetail> invalidReq =
                restTemplate.exchange(
                        "/api/v1/documents/extract",
                        HttpMethod.POST,
                        withTenant(
                                tenant,
                                null,
                                new ExtractDocumentRequest(
                                        UUID.randomUUID(), DocumentType.RECEIPT, " ", null, " ")),
                        ProblemDetail.class);
        assertThat(invalidReq.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void uploadsPresignedTextFileExtractsMasksPanRecordsOutboxReplaysAndIsolatesTenants() {
        TenantId alpha = TenantId.random();
        TenantId beta = TenantId.random();
        UUID caseId = UUID.randomUUID();

        ResponseEntity<PresignedTicketResponse> ticket =
                restTemplate.exchange(
                        "/api/v1/documents/presign",
                        HttpMethod.POST,
                        withTenant(
                                alpha,
                                null,
                                new PresignDocumentRequest(
                                        caseId, DocumentType.RECEIPT, "cloudscale-receipt.txt")),
                        PresignedTicketResponse.class);
        assertThat(ticket.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(ticket.getBody()).isNotNull();

        String rawReceipt =
                """
                Merchant: CloudScale Hosting Inc.
                Order ID: ORD-88412
                Total: $485.00 USD
                Card: 4111-1111-1111-1111
                Contact: buyer@example.com
                """;
        String base64Text =
                Base64.getEncoder().encodeToString(rawReceipt.getBytes(StandardCharsets.UTF_8));
        UploadDocumentRequest uploadReq =
                new UploadDocumentRequest(
                        caseId,
                        DocumentType.RECEIPT,
                        "cloudscale-receipt.txt",
                        "text/plain",
                        ticket.getBody().objectKey(),
                        base64Text);

        ResponseEntity<EvidenceDocumentResponse> uploaded =
                restTemplate.exchange(
                        "/api/v1/documents/upload",
                        HttpMethod.POST,
                        withTenant(alpha, "upload-idem-1", uploadReq),
                        EvidenceDocumentResponse.class);
        assertThat(uploaded.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(uploaded.getHeaders().getFirst(CorrelationHeaders.IDEMPOTENT_REPLAYED))
                .isEqualTo("false");
        assertThat(uploaded.getBody()).isNotNull();
        UUID docId = uploaded.getBody().id();
        assertThat(uploaded.getBody().maskedPanCount()).isEqualTo(1);
        assertThat(uploaded.getBody().piiRedactedCount()).isEqualTo(1);
        assertThat(uploaded.getBody().redactedText())
                .contains("****-****-****-1111")
                .contains("[REDACTED_EMAIL]")
                .doesNotContain("4111-1111-1111-1111")
                .doesNotContain("buyer@example.com");

        Integer outboxCount =
                jdbcClient
                        .sql(
                                "SELECT COUNT(*) FROM outbox_event WHERE tenant_id = :tenantId AND aggregate_id = :caseId AND topic = 'document.evidence.extracted.v1'")
                        .param("tenantId", alpha.value())
                        .param("caseId", caseId.toString())
                        .query(Integer.class)
                        .single();
        assertThat(outboxCount).isEqualTo(1);

        ResponseEntity<EvidenceDocumentResponse> replayed =
                restTemplate.exchange(
                        "/api/v1/documents/upload",
                        HttpMethod.POST,
                        withTenant(alpha, "upload-idem-1", uploadReq),
                        EvidenceDocumentResponse.class);
        assertThat(replayed.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(replayed.getHeaders().getFirst(CorrelationHeaders.IDEMPOTENT_REPLAYED))
                .isEqualTo("true");
        assertThat(replayed.getBody()).isNotNull();
        assertThat(replayed.getBody().id()).isEqualTo(docId);

        ResponseEntity<ProblemDetail> betaFetch =
                restTemplate.exchange(
                        "/api/v1/documents/" + docId,
                        HttpMethod.GET,
                        withTenant(beta, null, null),
                        ProblemDetail.class);
        assertThat(betaFetch.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);

        UploadDocumentRequest mutatedUpload =
                new UploadDocumentRequest(
                        caseId,
                        DocumentType.RECEIPT,
                        "cloudscale-receipt.txt",
                        "text/plain",
                        ticket.getBody().objectKey(),
                        Base64.getEncoder()
                                .encodeToString(
                                        "Merchant: Different Store\nTotal: $19.99 USD"
                                                .getBytes(StandardCharsets.UTF_8)));
        ResponseEntity<ProblemDetail> uploadMismatch =
                restTemplate.exchange(
                        "/api/v1/documents/upload",
                        HttpMethod.POST,
                        withTenant(alpha, "upload-idem-1", mutatedUpload),
                        ProblemDetail.class);
        assertThat(uploadMismatch.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);

        UploadDocumentRequest crossTenantObjectKey =
                new UploadDocumentRequest(
                        caseId,
                        DocumentType.RECEIPT,
                        "spoof.txt",
                        "text/plain",
                        "tenants/" + beta + "/cases/" + caseId + "/spoof.txt",
                        base64Text);
        ResponseEntity<ProblemDetail> crossTenantResp =
                restTemplate.exchange(
                        "/api/v1/documents/upload",
                        HttpMethod.POST,
                        withTenant(alpha, null, crossTenantObjectKey),
                        ProblemDetail.class);
        assertThat(crossTenantResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(crossTenantResp.getBody()).isNotNull();
        assertThat(crossTenantResp.getBody().getTitle()).isEqualTo("Invalid Document Upload");
    }

    @Test
    void uploadsSyntheticPdfAndMasksPan() {
        TenantId alpha = TenantId.random();
        UUID caseId = UUID.randomUUID();
        String syntheticPdf =
                "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\nBT\n"
                        + "(Merchant: CloudScale Inc. Card: 4111-1111-1111-1111 Total: $485.00 USD)\n"
                        + "ET\n";
        String base64Pdf =
                Base64.getEncoder()
                        .encodeToString(syntheticPdf.getBytes(StandardCharsets.ISO_8859_1));

        UploadDocumentRequest uploadReq =
                new UploadDocumentRequest(
                        caseId,
                        DocumentType.RECEIPT,
                        "receipt.pdf",
                        "application/pdf",
                        null,
                        base64Pdf);

        ResponseEntity<EvidenceDocumentResponse> uploaded =
                restTemplate.exchange(
                        "/api/v1/documents/upload",
                        HttpMethod.POST,
                        withTenant(alpha, null, uploadReq),
                        EvidenceDocumentResponse.class);
        assertThat(uploaded.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        assertThat(uploaded.getBody()).isNotNull();
        assertThat(uploaded.getBody().maskedPanCount()).isEqualTo(1);
        assertThat(uploaded.getBody().redactedText())
                .contains("****-****-****-1111")
                .doesNotContain("4111-1111-1111-1111");
    }

    @Test
    void rejectsInvalidUploadPayloadsWithProblemDetail() {
        TenantId tenant = TenantId.random();
        UUID caseId = UUID.randomUUID();

        ResponseEntity<ProblemDetail> invalidBase64 =
                restTemplate.exchange(
                        "/api/v1/documents/upload",
                        HttpMethod.POST,
                        withTenant(
                                tenant,
                                null,
                                new UploadDocumentRequest(
                                        caseId,
                                        DocumentType.RECEIPT,
                                        "receipt.txt",
                                        "text/plain",
                                        null,
                                        "not-valid-base64!!!")),
                        ProblemDetail.class);
        assertThat(invalidBase64.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(invalidBase64.getBody()).isNotNull();
        assertThat(invalidBase64.getBody().getTitle()).isEqualTo("Invalid Document Upload");

        ResponseEntity<ProblemDetail> emptyContent =
                restTemplate.exchange(
                        "/api/v1/documents/upload",
                        HttpMethod.POST,
                        withTenant(
                                tenant,
                                null,
                                new UploadDocumentRequest(
                                        caseId,
                                        DocumentType.RECEIPT,
                                        "receipt.txt",
                                        "text/plain",
                                        null,
                                        "   ")),
                        ProblemDetail.class);
        assertThat(emptyContent.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        int maxBase64Len = ((EvidenceFileTextDecoder.MAX_DECODED_BYTES + 2) / 3) * 4 + 16;
        String oversized = "A".repeat(maxBase64Len + 4);
        ResponseEntity<ProblemDetail> oversizedResp =
                restTemplate.exchange(
                        "/api/v1/documents/upload",
                        HttpMethod.POST,
                        withTenant(
                                tenant,
                                null,
                                new UploadDocumentRequest(
                                        caseId,
                                        DocumentType.RECEIPT,
                                        "huge.txt",
                                        "text/plain",
                                        null,
                                        oversized)),
                        ProblemDetail.class);
        assertThat(oversizedResp.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(oversizedResp.getBody()).isNotNull();
        assertThat(oversizedResp.getBody().getTitle()).isEqualTo("Invalid Document Upload");

        String blankTextBase64 =
                Base64.getEncoder().encodeToString("   \n\t ".getBytes(StandardCharsets.UTF_8));
        ResponseEntity<ProblemDetail> blankExtracted =
                restTemplate.exchange(
                        "/api/v1/documents/upload",
                        HttpMethod.POST,
                        withTenant(
                                tenant,
                                null,
                                new UploadDocumentRequest(
                                        caseId,
                                        DocumentType.RECEIPT,
                                        "blank.txt",
                                        "text/plain",
                                        null,
                                        blankTextBase64)),
                        ProblemDetail.class);
        assertThat(blankExtracted.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(blankExtracted.getBody()).isNotNull();
        assertThat(blankExtracted.getBody().getTitle()).isEqualTo("Invalid Document Upload");

        String validBase64 =
                Base64.getEncoder()
                        .encodeToString("Merchant: Acme".getBytes(StandardCharsets.UTF_8));
        TenantId otherTenant = TenantId.random();
        for (String badObjectKey :
                new String[] {
                    "tenants/" + tenant + "/../tenants/" + otherTenant + "/secret.txt",
                    "tenants/" + tenant + "/cases/..\\secret.txt",
                    "tenants/" + tenant + "/cases/\u0007secret.txt",
                    "tenants/" + tenant + "//cases/secret.txt",
                    "tenants/" + tenant + "/./cases/secret.txt"
                }) {
            ResponseEntity<ProblemDetail> rejectedKey =
                    restTemplate.exchange(
                            "/api/v1/documents/upload",
                            HttpMethod.POST,
                            withTenant(
                                    tenant,
                                    null,
                                    new UploadDocumentRequest(
                                            caseId,
                                            DocumentType.RECEIPT,
                                            "receipt.txt",
                                            "text/plain",
                                            badObjectKey,
                                            validBase64)),
                            ProblemDetail.class);
            assertThat(rejectedKey.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
            assertThat(rejectedKey.getBody()).isNotNull();
            assertThat(rejectedKey.getBody().getTitle()).isEqualTo("Invalid Document Upload");
        }
    }

    private static <T> HttpEntity<T> withTenant(TenantId tenantId, String idempotencyKey, T body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(CorrelationHeaders.TENANT_ID, tenantId.toString());
        if (idempotencyKey != null) {
            headers.set(CorrelationHeaders.IDEMPOTENCY_KEY, idempotencyKey);
        }
        return new HttpEntity<>(body, headers);
    }
}

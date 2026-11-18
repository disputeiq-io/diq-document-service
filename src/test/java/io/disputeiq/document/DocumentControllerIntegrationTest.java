package io.disputeiq.document;

import static org.assertj.core.api.Assertions.assertThat;

import io.disputeiq.document.api.EvidenceDocumentListResponse;
import io.disputeiq.document.api.EvidenceDocumentResponse;
import io.disputeiq.document.api.ExtractDocumentRequest;
import io.disputeiq.document.api.PresignDocumentRequest;
import io.disputeiq.document.api.PresignedTicketResponse;
import io.disputeiq.document.domain.DocumentType;
import io.disputeiq.platform.tenancy.TenantId;
import io.disputeiq.platform.web.CorrelationHeaders;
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

    private static <T> HttpEntity<T> withTenant(TenantId tenantId, String idempotencyKey, T body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(CorrelationHeaders.TENANT_ID, tenantId.toString());
        if (idempotencyKey != null) {
            headers.set(CorrelationHeaders.IDEMPOTENCY_KEY, idempotencyKey);
        }
        return new HttpEntity<>(body, headers);
    }
}

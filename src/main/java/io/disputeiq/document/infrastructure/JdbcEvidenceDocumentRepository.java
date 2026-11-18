package io.disputeiq.document.infrastructure;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.disputeiq.document.domain.DocumentType;
import io.disputeiq.document.domain.EvidenceDocument;
import io.disputeiq.document.domain.EvidenceDocumentRepository;
import io.disputeiq.events.v1.DocumentEvidenceExtractedEvent;
import io.disputeiq.events.v1.TopicNames;
import io.disputeiq.platform.tenancy.TenantId;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** JDBC repository persisting redacted evidence and atomic outbox events per tenant. */
@Repository
public class JdbcEvidenceDocumentRepository implements EvidenceDocumentRepository {

    private static final TypeReference<Map<String, String>> MAP_TYPE = new TypeReference<>() {};

    private final JdbcClient jdbcClient;
    private final TenantRlsContext rlsContext;
    private final ObjectMapper objectMapper;

    public JdbcEvidenceDocumentRepository(
            JdbcClient jdbcClient, TenantRlsContext rlsContext, ObjectMapper objectMapper) {
        this.jdbcClient = jdbcClient;
        this.rlsContext = rlsContext;
        this.objectMapper = objectMapper;
    }

    @Override
    @Transactional
    public EvidenceDocument save(EvidenceDocument document) {
        rlsContext.apply(jdbcClient, document.tenantId());
        jdbcClient
                .sql(
                        """
                        INSERT INTO evidence_document (
                            id, tenant_id, case_id, idempotency_key, document_type, file_name,
                            object_key, redacted_text, masked_pan_count, pii_redacted_count,
                            extracted_fields_json, created_at
                        ) VALUES (
                            :id, :tenantId, :caseId, :idempotencyKey, :documentType, :fileName,
                            :objectKey, :redactedText, :maskedPanCount, :piiRedactedCount,
                            :extractedFieldsJson, :createdAt
                        )
                        """)
                .param("id", document.id())
                .param("tenantId", document.tenantId().value())
                .param("caseId", document.caseId())
                .param("idempotencyKey", document.idempotencyKey())
                .param("documentType", document.documentType().name())
                .param("fileName", document.fileName())
                .param("objectKey", document.objectKey())
                .param("redactedText", document.redactedText())
                .param("maskedPanCount", document.maskedPanCount())
                .param("piiRedactedCount", document.piiRedactedCount())
                .param("extractedFieldsJson", toJson(document.extractedFields()))
                .param("createdAt", OffsetDateTime.ofInstant(document.createdAt(), ZoneOffset.UTC))
                .update();

        UUID eventId = UUID.randomUUID();
        DocumentEvidenceExtractedEvent event =
                new DocumentEvidenceExtractedEvent(
                        eventId.toString(),
                        document.tenantId().toString(),
                        document.id().toString(),
                        document.caseId().toString(),
                        document.documentType().name(),
                        document.objectKey(),
                        document.extractedFields().getOrDefault("redactedSummary", ""),
                        document.maskedPanCount(),
                        document.piiRedactedCount(),
                        document.extractedFields(),
                        document.createdAt().toString());
        jdbcClient
                .sql(
                        """
                        INSERT INTO outbox_event (
                            id, tenant_id, aggregate_type, aggregate_id,
                            event_type, topic, payload_json, status, created_at
                        ) VALUES (
                            :id, :tenantId, :aggregateType, :aggregateId,
                            :eventType, :topic, :payloadJson, :status, :createdAt
                        )
                        """)
                .param("id", eventId)
                .param("tenantId", document.tenantId().value())
                .param("aggregateType", "EVIDENCE_DOCUMENT")
                .param("aggregateId", document.caseId().toString())
                .param("eventType", TopicNames.DOCUMENT_EVIDENCE_EXTRACTED_V1)
                .param("topic", TopicNames.DOCUMENT_EVIDENCE_EXTRACTED_V1)
                .param("payloadJson", toJson(event))
                .param("status", "PENDING")
                .param("createdAt", OffsetDateTime.ofInstant(document.createdAt(), ZoneOffset.UTC))
                .update();
        return document;
    }

    @Override
    @Transactional(readOnly = true)
    public List<EvidenceDocument> findByTenantId(TenantId tenantId) {
        rlsContext.apply(jdbcClient, tenantId);
        return jdbcClient
                .sql(
                        """
                        SELECT id, tenant_id, case_id, idempotency_key, document_type, file_name,
                               object_key, redacted_text, masked_pan_count, pii_redacted_count,
                               extracted_fields_json, created_at
                          FROM evidence_document
                         WHERE tenant_id = :tenantId
                         ORDER BY created_at DESC
                        """)
                .param("tenantId", tenantId.value())
                .query(this::mapRow)
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public List<EvidenceDocument> findByCaseId(TenantId tenantId, UUID caseId) {
        rlsContext.apply(jdbcClient, tenantId);
        return jdbcClient
                .sql(
                        """
                        SELECT id, tenant_id, case_id, idempotency_key, document_type, file_name,
                               object_key, redacted_text, masked_pan_count, pii_redacted_count,
                               extracted_fields_json, created_at
                          FROM evidence_document
                         WHERE tenant_id = :tenantId AND case_id = :caseId
                         ORDER BY created_at DESC
                        """)
                .param("tenantId", tenantId.value())
                .param("caseId", caseId)
                .query(this::mapRow)
                .list();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<EvidenceDocument> findByIdempotencyKey(
            TenantId tenantId, String idempotencyKey) {
        rlsContext.apply(jdbcClient, tenantId);
        return jdbcClient
                .sql(
                        """
                        SELECT id, tenant_id, case_id, idempotency_key, document_type, file_name,
                               object_key, redacted_text, masked_pan_count, pii_redacted_count,
                               extracted_fields_json, created_at
                          FROM evidence_document
                         WHERE tenant_id = :tenantId AND idempotency_key = :idempotencyKey
                        """)
                .param("tenantId", tenantId.value())
                .param("idempotencyKey", idempotencyKey)
                .query(this::mapRow)
                .optional();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<EvidenceDocument> findById(TenantId tenantId, UUID id) {
        rlsContext.apply(jdbcClient, tenantId);
        return jdbcClient
                .sql(
                        """
                        SELECT id, tenant_id, case_id, idempotency_key, document_type, file_name,
                               object_key, redacted_text, masked_pan_count, pii_redacted_count,
                               extracted_fields_json, created_at
                          FROM evidence_document
                         WHERE tenant_id = :tenantId AND id = :id
                        """)
                .param("tenantId", tenantId.value())
                .param("id", id)
                .query(this::mapRow)
                .optional();
    }

    private EvidenceDocument mapRow(ResultSet rs, int rowNum) throws SQLException {
        return new EvidenceDocument(
                rs.getObject("id", UUID.class),
                new TenantId(rs.getObject("tenant_id", UUID.class)),
                rs.getObject("case_id", UUID.class),
                rs.getString("idempotency_key"),
                DocumentType.valueOf(rs.getString("document_type")),
                rs.getString("file_name"),
                rs.getString("object_key"),
                rs.getString("redacted_text"),
                rs.getInt("masked_pan_count"),
                rs.getInt("pii_redacted_count"),
                fromJsonMap(rs.getString("extracted_fields_json")),
                rs.getObject("created_at", OffsetDateTime.class).toInstant());
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize document payload", ex);
        }
    }

    private Map<String, String> fromJsonMap(String json) {
        try {
            return objectMapper.readValue(json, MAP_TYPE);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to deserialize extracted fields", ex);
        }
    }
}

package io.disputeiq.document.domain;

import io.disputeiq.platform.tenancy.TenantId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Tenant-scoped persistence port for redacted evidence documents and atomic outbox events. */
public interface EvidenceDocumentRepository {

    EvidenceDocument save(EvidenceDocument document);

    List<EvidenceDocument> findByTenantId(TenantId tenantId);

    List<EvidenceDocument> findByCaseId(TenantId tenantId, UUID caseId);

    Optional<EvidenceDocument> findByIdempotencyKey(TenantId tenantId, String idempotencyKey);

    Optional<EvidenceDocument> findById(TenantId tenantId, UUID id);
}

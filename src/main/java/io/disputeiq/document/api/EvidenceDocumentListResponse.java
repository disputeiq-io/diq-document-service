package io.disputeiq.document.api;

import java.util.List;

/** Collection envelope for tenant-scoped evidence documents. */
public record EvidenceDocumentListResponse(List<EvidenceDocumentResponse> items) {}

package io.disputeiq.document.application;

import java.util.UUID;

/** Raised when a document does not exist or belongs to another tenant. */
public class DocumentNotFoundException extends RuntimeException {

    public DocumentNotFoundException(UUID documentId) {
        super("Evidence document not found: " + documentId);
    }
}

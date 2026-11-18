package io.disputeiq.document.application;

/** Raised when a document extraction key is reused with a mismatched payload. */
public class DocumentIdempotencyConflictException extends RuntimeException {

    public DocumentIdempotencyConflictException(String idempotencyKey) {
        super("Idempotency-Key '" + idempotencyKey + "' was already used with a different payload");
    }
}

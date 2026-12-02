package io.disputeiq.document.application;

/** Raised when an uploaded document fails size, encoding, or text extraction validation. */
public class InvalidDocumentUploadException extends RuntimeException {

    public InvalidDocumentUploadException(String message) {
        super(message);
    }
}

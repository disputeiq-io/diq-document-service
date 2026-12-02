package io.disputeiq.document.api;

import io.disputeiq.document.application.DocumentIdempotencyConflictException;
import io.disputeiq.document.application.DocumentNotFoundException;
import io.disputeiq.document.application.InvalidDocumentUploadException;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** Maps document domain and validation errors to RFC 9457 {@code application/problem+json}. */
@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(
                        HttpStatus.BAD_REQUEST, "Document request validation failed");
        problem.setType(URI.create("https://disputeiq.io/errors/validation-failed"));
        problem.setTitle("Validation Failed");
        return problem;
    }

    @ExceptionHandler(InvalidDocumentUploadException.class)
    public ProblemDetail handleInvalidUpload(InvalidDocumentUploadException ex) {
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
        problem.setType(URI.create("https://disputeiq.io/errors/invalid-document-upload"));
        problem.setTitle("Invalid Document Upload");
        return problem;
    }

    @ExceptionHandler(DocumentNotFoundException.class)
    public ProblemDetail handleNotFound(DocumentNotFoundException ex) {
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        problem.setType(URI.create("https://disputeiq.io/errors/document-not-found"));
        problem.setTitle("Document Not Found");
        return problem;
    }

    @ExceptionHandler(DocumentIdempotencyConflictException.class)
    public ProblemDetail handleIdempotencyConflict(DocumentIdempotencyConflictException ex) {
        ProblemDetail problem =
                ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
        problem.setType(URI.create("https://disputeiq.io/errors/idempotency-conflict"));
        problem.setTitle("Idempotency Key Payload Mismatch");
        return problem;
    }
}

# diq-document-service

Evidence Intelligent Document Processing (IDP) microservice handling presigned uploads, text extraction, structured field parsing, and Luhn PAN/PII redaction prior to storage or Kafka emission for **DisputeIQ**.

- **Default Port**: `8083`
- **Endpoints**:
  - `POST /api/v1/documents/presign`: Issue presigned upload metadata for case evidence.
  - `POST /api/v1/documents/upload`: Upload a base64-encoded evidence file (up to 5 MB), extract text from UTF-8 text or PDF payloads, and scrub Luhn PANs, emails, and phone numbers before storage or outbox emission.
  - `POST /api/v1/documents/extract`: Extract structured evidence fields and redact Luhn PANs, emails, and phone numbers.
  - `GET /api/v1/documents`: List redacted evidence artifacts (filterable by `caseId`).
  - `GET /api/v1/documents/{documentId}`: Retrieve a single redacted evidence document.
  - `GET /api/v1/system/info`: Service & Java 21 virtual-thread telemetry.

## Build & Verify

```powershell
Set-Location D:\Projects\disputeiq\diq-document-service
.\gradlew.bat check --no-daemon
```

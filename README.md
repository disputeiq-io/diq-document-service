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

## Helm Chart

The `chart/` directory packages `diq-document-service` on top of the shared `diq-helm-library` chart (`ServiceAccount`, restricted PSS `Deployment`, `ClusterIP` `Service` on port `8083`, optional `PodDisruptionBudget`, and Istio `AuthorizationPolicy` allowing `cluster.local/ns/diq-apps/sa/diq-gateway` and `cluster.local/ns/diq-apps/sa/diq-agent-service`).

Configure database connectivity via chart `env` overrides (`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`) when deploying outside local defaults.

```powershell
Set-Location D:\Projects\disputeiq\diq-document-service
helm dependency update chart
helm lint chart
helm template diq-document-service chart
```

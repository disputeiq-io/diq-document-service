# diq-document-service

Presigned S3 evidence uploads, Tika parsing, IDP extraction, PII redaction

- **Port**: 8083
- **Backing Store**: MinIO + PostgreSQL (doc_db)

## Verify

```powershell
.\gradlew.bat check
```
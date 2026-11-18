# diq-document-service

- **Role**: Presigned S3 evidence uploads, Tika parsing, IDP extraction, PII redaction
- **Port**: 8083
- **Backing Store**: MinIO + PostgreSQL (doc_db)
- **Publishes**: document.evidence.uploaded.v1, document.evidence.extracted.v1
- **Consumes**: dispute.case.filed.v1
- **Verification**: `.\gradlew.bat check`

Follow `.agents/skills/disputeiq-engineering/SKILL.md`.
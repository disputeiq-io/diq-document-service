ALTER TABLE evidence_document ENABLE ROW LEVEL SECURITY;
ALTER TABLE evidence_document FORCE ROW LEVEL SECURITY;

CREATE POLICY evidence_document_tenant_isolation ON evidence_document
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);

ALTER TABLE outbox_event ENABLE ROW LEVEL SECURITY;
ALTER TABLE outbox_event FORCE ROW LEVEL SECURITY;

CREATE POLICY doc_outbox_tenant_isolation ON outbox_event
    USING (tenant_id = current_setting('app.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('app.tenant_id', true)::uuid);

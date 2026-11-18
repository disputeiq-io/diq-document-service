package io.disputeiq.document.infrastructure;

import io.disputeiq.document.application.EvidenceDocumentUseCase;
import io.disputeiq.document.application.StructuredDocumentExtractor;
import io.disputeiq.document.domain.EvidenceDocumentRepository;
import io.disputeiq.platform.privacy.PiiRedactor;
import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Infrastructure wiring for PII redaction and structured IDP document extraction. */
@Configuration
public class DocumentConfig {

    @Bean
    public PiiRedactor piiRedactor() {
        return new PiiRedactor();
    }

    @Bean
    public StructuredDocumentExtractor structuredDocumentExtractor(PiiRedactor piiRedactor) {
        return new StructuredDocumentExtractor(piiRedactor);
    }

    @Bean
    public EvidenceDocumentUseCase evidenceDocumentUseCase(
            EvidenceDocumentRepository repository,
            StructuredDocumentExtractor extractor,
            Clock clock) {
        return new EvidenceDocumentUseCase(repository, extractor, clock);
    }
}

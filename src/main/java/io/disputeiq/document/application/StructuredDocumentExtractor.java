package io.disputeiq.document.application;

import io.disputeiq.platform.privacy.PiiRedactor;
import io.disputeiq.platform.privacy.RedactionResult;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic IDP extractor that redacts cardholder PANs and PII before parsing structured
 * receipt, tracking, and rebuttal attributes.
 */
public class StructuredDocumentExtractor {

    private static final Pattern MERCHANT_PATTERN =
            Pattern.compile("(?im)^(?:Merchant|Seller|Vendor)\\s*:\\s*([^\\r\\n]+)$");
    private static final Pattern AMOUNT_PATTERN =
            Pattern.compile(
                    "(?i)(?:Total|Amount)\\s*:?\\s*(?:\\$|USD\\s*|EUR\\s*|GBP\\s*)?([0-9]+(?:\\.[0-9]{2})?)");
    private static final Pattern CURRENCY_PATTERN =
            Pattern.compile("(?i)\\b(USD|EUR|GBP|CAD|AUD)\\b");
    private static final Pattern ORDER_PATTERN =
            Pattern.compile(
                    "(?i)(?:Order|Invoice|Receipt|Ref)\\s*(?:#|ID|No)?\\s*:?\\s*([A-Z0-9-]{4,32})");
    private static final Pattern TRACKING_PATTERN =
            Pattern.compile(
                    "(?i)(?:Tracking|AWB|Shipment)\\s*(?:#|No|ID)?\\s*:?\\s*([A-Z0-9-]{6,36})");
    private static final Pattern MASKED_PAN_PATTERN =
            Pattern.compile("(\\*{4}-\\*{4}-\\*{4}-\\d{4})");

    private final PiiRedactor redactor;

    public StructuredDocumentExtractor(PiiRedactor redactor) {
        this.redactor = Objects.requireNonNull(redactor, "redactor must not be null");
    }

    public ExtractionOutcome extract(String rawText) {
        RedactionResult redaction = redactor.redact(rawText);
        String sanitized = redaction.redactedText();

        Map<String, String> fields = new LinkedHashMap<>();
        putIfPresent(fields, "merchant", findGroup(sanitized, MERCHANT_PATTERN));
        putIfPresent(fields, "amount", findGroup(sanitized, AMOUNT_PATTERN));
        putIfPresent(fields, "currency", findUpperGroup(sanitized, CURRENCY_PATTERN));
        putIfPresent(fields, "orderId", findGroup(sanitized, ORDER_PATTERN));
        putIfPresent(fields, "trackingNumber", findGroup(sanitized, TRACKING_PATTERN));
        putIfPresent(fields, "maskedPan", findGroup(sanitized, MASKED_PAN_PATTERN));
        fields.put("redactedSummary", summarize(sanitized));

        return new ExtractionOutcome(
                sanitized,
                redaction.maskedPanCount(),
                redaction.piiRedactedCount(),
                Map.copyOf(fields));
    }

    private static void putIfPresent(Map<String, String> target, String key, String value) {
        if (value != null && !value.isBlank()) {
            target.put(key, value.strip());
        }
    }

    private static String findGroup(String text, Pattern pattern) {
        Matcher matcher = pattern.matcher(text);
        return matcher.find() ? matcher.group(1).strip() : null;
    }

    private static String findUpperGroup(String text, Pattern pattern) {
        String match = findGroup(text, pattern);
        return match == null ? null : match.toUpperCase();
    }

    private static String summarize(String text) {
        String normalized = text.replaceAll("\\s+", " ").strip();
        if (normalized.length() <= 160) {
            return normalized;
        }
        return normalized.substring(0, 157) + "...";
    }

    public record ExtractionOutcome(
            String redactedText,
            int maskedPanCount,
            int piiRedactedCount,
            Map<String, String> extractedFields) {}
}

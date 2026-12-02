package io.disputeiq.document.application;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure Java decoder that validates base64-encoded evidence uploads and extracts readable text from
 * plain-text or PDF payloads before PAN/PII redaction.
 */
public final class EvidenceFileTextDecoder {

    public static final int MAX_DECODED_BYTES = 5 * 1024 * 1024;
    private static final int MAX_BASE64_LENGTH = ((MAX_DECODED_BYTES + 2) / 3) * 4 + 16;
    private static final Pattern PRINTABLE_RUN_PATTERN = Pattern.compile("[\\x20-\\x7E]{4,}");
    private static final Pattern PDF_OBJ_HEADER_PATTERN = Pattern.compile("^\\d+\\s+\\d+\\s+obj$");
    private static final Set<String> PDF_STRUCTURAL_TOKENS =
            Set.of("obj", "endobj", "stream", "endstream", "xref", "trailer", "startxref");

    private EvidenceFileTextDecoder() {}

    public static String decodeText(String fileName, String contentType, String contentBase64) {
        byte[] decoded = decodeBase64(contentBase64);
        String rawText =
                isPdf(fileName, contentType, decoded)
                        ? extractPdfText(decoded)
                        : new String(decoded, StandardCharsets.UTF_8);
        String normalized = normalizeText(rawText);
        if (normalized.isBlank()) {
            throw new InvalidDocumentUploadException(
                    "No extractable text found in uploaded document");
        }
        return normalized;
    }

    private static byte[] decodeBase64(String contentBase64) {
        if (contentBase64 == null) {
            throw new InvalidDocumentUploadException("Uploaded file content must not be empty");
        }
        if (contentBase64.length() > MAX_BASE64_LENGTH * 2) {
            throw new InvalidDocumentUploadException(
                    "Uploaded file exceeds maximum allowed size of 5 MB");
        }
        String compact = stripWhitespace(contentBase64);
        if (compact.isEmpty()) {
            throw new InvalidDocumentUploadException("Uploaded file content must not be empty");
        }
        final byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(compact);
        } catch (IllegalArgumentException ex) {
            throw new InvalidDocumentUploadException("Uploaded file content is not valid base64");
        }
        if (decoded.length == 0) {
            throw new InvalidDocumentUploadException("Uploaded file content must not be empty");
        }
        if (decoded.length > MAX_DECODED_BYTES) {
            throw new InvalidDocumentUploadException(
                    "Uploaded file exceeds maximum allowed size of 5 MB");
        }
        return decoded;
    }

    private static String stripWhitespace(String input) {
        StringBuilder sb = new StringBuilder(Math.min(input.length(), MAX_BASE64_LENGTH + 1));
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (!Character.isWhitespace(c)) {
                if (sb.length() >= MAX_BASE64_LENGTH) {
                    throw new InvalidDocumentUploadException(
                            "Uploaded file exceeds maximum allowed size of 5 MB");
                }
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static boolean isPdf(String fileName, String contentType, byte[] decoded) {
        boolean hasPdfMagic =
                decoded.length >= 4
                        && decoded[0] == '%'
                        && decoded[1] == 'P'
                        && decoded[2] == 'D'
                        && decoded[3] == 'F';
        boolean hasPdfExtension =
                fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".pdf");
        boolean hasPdfContentType =
                contentType != null && contentType.toLowerCase(Locale.ROOT).contains("pdf");
        return hasPdfMagic || hasPdfExtension || hasPdfContentType;
    }

    private static String extractPdfText(byte[] decoded) {
        String raw = new String(decoded, StandardCharsets.ISO_8859_1);
        String literalText = extractPdfLiteralStrings(raw);
        if (!literalText.isBlank()) {
            return literalText;
        }
        return extractPrintableAsciiRuns(raw);
    }

    private static String extractPdfLiteralStrings(String raw) {
        StringBuilder out = new StringBuilder();
        StringBuilder current = new StringBuilder();
        int depth = 0;
        boolean escaped = false;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (depth == 0) {
                if (c == '(') {
                    depth = 1;
                    current.setLength(0);
                } else if (isStreamKeywordAt(raw, i)) {
                    i = findEndOfStream(raw, i);
                }
                continue;
            }
            if (escaped) {
                current.append(unescapePdfChar(c));
                escaped = false;
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '(') {
                depth++;
                current.append(c);
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    appendTokenIfNonBlank(out, current.toString());
                } else {
                    current.append(c);
                }
            } else {
                current.append(c);
            }
        }
        return out.toString();
    }

    private static int findEndOfStream(String raw, int streamStart) {
        int endStream = raw.indexOf("endstream", streamStart + 6);
        return endStream >= 0 ? endStream + 8 : raw.length() - 1;
    }

    private static boolean isStreamKeywordAt(String raw, int index) {
        if (!raw.startsWith("stream", index)) {
            return false;
        }
        boolean validStart = index == 0 || isPdfDelimiterOrWhitespace(raw.charAt(index - 1));
        int after = index + 6;
        boolean validEnd =
                after < raw.length() && (raw.charAt(after) == '\n' || raw.charAt(after) == '\r');
        return validStart && validEnd;
    }

    private static boolean isPdfDelimiterOrWhitespace(char c) {
        return Character.isWhitespace(c) || "()<>[]{}/%".indexOf(c) >= 0;
    }

    private static char unescapePdfChar(char c) {
        return switch (c) {
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            case '(', ')', '\\' -> c;
            default -> c;
        };
    }

    private static String extractPrintableAsciiRuns(String raw) {
        StringBuilder out = new StringBuilder();
        Matcher matcher = PRINTABLE_RUN_PATTERN.matcher(raw);
        while (matcher.find()) {
            String candidate = matcher.group().strip();
            if (!isPdfStructuralToken(candidate)) {
                appendTokenIfNonBlank(out, candidate);
            }
        }
        return out.toString();
    }

    private static boolean isPdfStructuralToken(String token) {
        String lower = token.toLowerCase(Locale.ROOT);
        return PDF_STRUCTURAL_TOKENS.contains(lower)
                || token.startsWith("%PDF-")
                || token.startsWith("<<")
                || token.startsWith(">>")
                || PDF_OBJ_HEADER_PATTERN.matcher(lower).matches();
    }

    private static void appendTokenIfNonBlank(StringBuilder out, String token) {
        String trimmed = token.strip();
        if (trimmed.isEmpty()) {
            return;
        }
        if (!out.isEmpty()) {
            out.append('\n');
        }
        out.append(trimmed);
    }

    private static String normalizeText(String rawText) {
        return rawText.replace("\r\n", "\n")
                .replace('\r', '\n')
                .replaceAll("[\\u0000-\\u0008\\u000B-\\u001F\\u007F]", "")
                .replaceAll("[ \\t]+", " ")
                .replaceAll(" *\\n *", "\n")
                .replaceAll("\\n{3,}", "\n\n")
                .strip();
    }
}

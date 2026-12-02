package io.disputeiq.document;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.disputeiq.document.application.EvidenceFileTextDecoder;
import io.disputeiq.document.application.InvalidDocumentUploadException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class EvidenceFileTextDecoderTest {

    @Test
    void decodesUtf8TextFileWithOptionalBase64Whitespace() {
        String original =
                "Merchant: CloudScale Inc.\nCard: 4111-1111-1111-1111\r\nTotal: $485.00 USD\n";
        String encoded =
                Base64.getMimeEncoder(16, "\n".getBytes(StandardCharsets.UTF_8))
                        .encodeToString(original.getBytes(StandardCharsets.UTF_8));

        String decoded =
                EvidenceFileTextDecoder.decodeText("receipt.txt", "text/plain", "  " + encoded);

        assertThat(decoded)
                .isEqualTo(
                        "Merchant: CloudScale Inc.\nCard: 4111-1111-1111-1111\nTotal: $485.00 USD");
    }

    @Test
    void extractsLiteralTextAndUnescapesPdfTokens() {
        String pdf =
                "%PDF-1.4\n"
                        + "1 0 obj\n<< /Type /Catalog >>\nendobj\n"
                        + "BT\n"
                        + "(Merchant: CloudScale Inc. \\(US\\)\\\\Billing) Tj\n"
                        + "(Card: 4111-1111-1111-1111\\nTotal: $485.00 USD\\tPaid\\rDone) Tj\n"
                        + "ET\n";
        String encoded =
                Base64.getEncoder().encodeToString(pdf.getBytes(StandardCharsets.ISO_8859_1));

        String decoded =
                EvidenceFileTextDecoder.decodeText("evidence.pdf", "application/pdf", encoded);

        assertThat(decoded)
                .contains("Merchant: CloudScale Inc. (US)\\Billing")
                .contains("Card: 4111-1111-1111-1111")
                .contains("Total: $485.00 USD");
    }

    @Test
    void fallsBackToPrintableAsciiRunsForPdfWithoutLiteralTokens() {
        byte[] binaryLikePdf =
                ("%PDF-1.4\n1 0 obj\nstream\n\u0001\u0002Merchant Receipt CloudScale 485.00 USD\u0000\u0003\nendstream\nendobj\n")
                        .getBytes(StandardCharsets.ISO_8859_1);
        String encoded = Base64.getEncoder().encodeToString(binaryLikePdf);

        String decoded = EvidenceFileTextDecoder.decodeText("scan.dat", "application/pdf", encoded);

        assertThat(decoded).contains("Merchant Receipt CloudScale 485.00 USD");
        assertThat(decoded).doesNotContain("endstream").doesNotContain("endobj");
    }

    @Test
    void rejectsInvalidBase64() {
        assertThatThrownBy(
                        () ->
                                EvidenceFileTextDecoder.decodeText(
                                        "receipt.txt", "text/plain", "!!!not-base64!!!"))
                .isInstanceOf(InvalidDocumentUploadException.class)
                .hasMessage("Uploaded file content is not valid base64");
    }

    @Test
    void rejectsEmptyDecodedBytes() {
        assertThatThrownBy(() -> EvidenceFileTextDecoder.decodeText("empty.txt", "text/plain", ""))
                .isInstanceOf(InvalidDocumentUploadException.class);
    }

    @Test
    void rejectsOversizedBase64BeforeDecoding() {
        int maxAllowedBase64Len = ((EvidenceFileTextDecoder.MAX_DECODED_BYTES + 2) / 3) * 4 + 16;
        String oversized = "A".repeat(maxAllowedBase64Len + 4);

        assertThatThrownBy(
                        () ->
                                EvidenceFileTextDecoder.decodeText(
                                        "huge.txt", "text/plain", oversized))
                .isInstanceOf(InvalidDocumentUploadException.class);
    }

    @Test
    void rejectsOversizedWhitespacePaddedRawInputBeforeAllocation() {
        int maxRawLen = (((EvidenceFileTextDecoder.MAX_DECODED_BYTES + 2) / 3) * 4 + 16) * 2;
        String whitespacePadded = " ".repeat(maxRawLen + 1);

        assertThatThrownBy(
                        () ->
                                EvidenceFileTextDecoder.decodeText(
                                        "padded.txt", "text/plain", whitespacePadded))
                .isInstanceOf(InvalidDocumentUploadException.class)
                .hasMessage("Uploaded file exceeds maximum allowed size of 5 MB");
    }

    @Test
    void skipsBinaryStreamSegmentsWhenExtractingPdfLiteralText() {
        String pdf =
                "%PDF-1.4\n"
                        + "1 0 obj\n<< /Length 32 >>\n"
                        + "stream\n\u0000\u0001(binary) (unclosed\nendstream\nendobj\n"
                        + "BT\n(Merchant: CloudScale\u0007 Inc.) Tj\nET\n";
        String encoded =
                Base64.getEncoder().encodeToString(pdf.getBytes(StandardCharsets.ISO_8859_1));

        String decoded =
                EvidenceFileTextDecoder.decodeText("receipt.pdf", "application/pdf", encoded);

        assertThat(decoded).isEqualTo("Merchant: CloudScale Inc.");
        assertThat(decoded).doesNotContain("binary");
    }

    @Test
    void preservesPdfLiteralContainingStreamWhileStrippingActualBinaryStream() {
        String pdf =
                "%PDF-1.4\n"
                        + "1 0 obj\n<< /Length 22 >>\n"
                        + "stream\n\u0000\u0001(fake noise)\nendstream\nendobj\n"
                        + "BT\n"
                        + "(Merchant: Live stream of receipt) Tj\n"
                        + "(Note: line stream\ncontinuation) Tj\n"
                        + "(Card: 4111-1111-1111-1111) Tj\n"
                        + "ET\n";
        String encoded =
                Base64.getEncoder().encodeToString(pdf.getBytes(StandardCharsets.ISO_8859_1));

        String decoded =
                EvidenceFileTextDecoder.decodeText("receipt.pdf", "application/pdf", encoded);

        assertThat(decoded)
                .contains("Merchant: Live stream of receipt")
                .contains("Note: line stream\ncontinuation")
                .contains("Card: 4111-1111-1111-1111")
                .doesNotContain("fake noise");
    }

    @Test
    void rejectsDecodedBytesExceedingMaxDecodedBytes() {
        byte[] slightlyOverLimit = new byte[EvidenceFileTextDecoder.MAX_DECODED_BYTES + 1];
        Arrays.fill(slightlyOverLimit, (byte) 'a');
        String encoded = Base64.getEncoder().encodeToString(slightlyOverLimit);

        assertThatThrownBy(
                        () ->
                                EvidenceFileTextDecoder.decodeText(
                                        "over-5mb.txt", "text/plain", encoded))
                .isInstanceOf(InvalidDocumentUploadException.class)
                .hasMessage("Uploaded file exceeds maximum allowed size of 5 MB");
    }

    @Test
    void rejectsNullContentBase64() {
        assertThatThrownBy(() -> EvidenceFileTextDecoder.decodeText("null.txt", "text/plain", null))
                .isInstanceOf(InvalidDocumentUploadException.class);
    }

    @Test
    void detectsPdfByFilenameExtensionAndRejectsStructuralOnlyPdf() {
        String structuralOnly = "%PDF-1.4\n1 0 obj\n<< /Type /Catalog >>\nendobj\nxref\n";
        String encoded =
                Base64.getEncoder()
                        .encodeToString(structuralOnly.getBytes(StandardCharsets.ISO_8859_1));

        assertThatThrownBy(() -> EvidenceFileTextDecoder.decodeText("EMPTY.PDF", null, encoded))
                .isInstanceOf(InvalidDocumentUploadException.class)
                .hasMessage("No extractable text found in uploaded document");
    }

    @Test
    void rejectsBlankExtractedText() {
        String blankBase64 =
                Base64.getEncoder().encodeToString("   \r\n\t  ".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(
                        () ->
                                EvidenceFileTextDecoder.decodeText(
                                        "blank.txt", "text/plain", blankBase64))
                .isInstanceOf(InvalidDocumentUploadException.class)
                .hasMessage("No extractable text found in uploaded document");
    }
}

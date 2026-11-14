package kakeibo.contexts.imports.mail.infrastructure.gmail;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.api.services.gmail.model.Message;
import com.google.api.services.gmail.model.MessagePart;
import com.google.api.services.gmail.model.MessagePartBody;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import org.junit.jupiter.api.Test;

class GmailMimeDecoderTest {

    private final GmailMimeDecoder decoder = new GmailMimeDecoder();

    @Test
    void malformedMimeProducesSanitizedEmptyFallback() {
        Message malformed =
                new Message()
                        .setRaw(
                                Base64.getUrlEncoder()
                                        .withoutPadding()
                                        .encodeToString("not a valid MIME message".getBytes(StandardCharsets.UTF_8)));

        assertThat(decoder.decode(malformed).plainText()).isEmpty();
        assertThat(decoder.decode(malformed).sanitizedHtmlText()).isEmpty();
    }

    @Test
    void prefersPlainTextAndStripsHtmlMarkupWithoutFetchingAttachments() {
        Message message =
                new Message()
                        .setPayload(
                                new MessagePart()
                                        .setMimeType("multipart/alternative")
                                        .setParts(
                                                List.of(
                                                        part("text/html", "<p>Hello <b>HTML</b></p>"),
                                                        part("text/plain", "Hello plain"))));

        var decoded = decoder.decode(message);

        assertThat(decoded.plainText()).isEqualTo("Hello plain");
        assertThat(decoded.sanitizedHtmlText()).isEqualTo("Hello HTML");
    }

    @Test
    void decodesRawSourceLargerThanTextLimitWhenItsTextBodyIsSmall() {
        Message message = rawMime("small body", 300 * 1024);

        assertThat(decoder.decode(message).plainText()).isEqualTo("small body");
    }

    @Test
    void acceptsUnpaddedRawSourceAtOneMiBAndRejectsOneOverOneMiB() {
        assertThat(decoder.decode(rawMime("exact", 1024 * 1024)).plainText()).isEqualTo("exact");
        assertThat(decoder.decode(rawMime("over", 1024 * 1024 + 1)).plainText()).isEmpty();
    }

    @Test
    void acceptsPaddedBase64AtTheRawLimitAndRejectsOneByteOver() {
        assertThat(decoder.decode(rawMime("padded", 1024 * 1024, true)).plainText())
                .isEqualTo("padded");
        assertThat(decoder.decode(rawMime("over", 1024 * 1024 + 1, true)).plainText()).isEmpty();
    }

    @Test
    void rejectsTextPartOverTwoHundredFiftySixKiBBeforeStringMaterialization() {
        String under = "x".repeat(256 * 1024);
        String over = "x".repeat(256 * 1024 + 1);

        assertThat(decoder.decode(rawMime(under, 0)).plainText()).hasSize(under.length());
        assertThat(decoder.decode(rawMime(over, 0)).plainText()).isEmpty();
    }

    private MessagePart part(String mimeType, String text) {
        return new MessagePart()
                .setMimeType(mimeType)
                .setBody(
                        new MessagePartBody()
                                .setData(
                                        Base64.getUrlEncoder()
                                                .withoutPadding()
                                                .encodeToString(text.getBytes(StandardCharsets.UTF_8))));
    }

    private Message rawMime(String text, int targetRawBytes) {
        return rawMime(text, targetRawBytes, false);
    }

    private Message rawMime(String text, int targetRawBytes, boolean padded) {
        String prefix =
                "MIME-Version: 1.0\r\n"
                        + "Content-Type: multipart/mixed; boundary=fixture\r\n\r\n"
                        + "--fixture\r\nContent-Type: text/plain; charset=UTF-8\r\n\r\n"
                        + text
                        + "\r\n--fixture\r\nContent-Type: application/octet-stream\r\n"
                        + "Content-Disposition: attachment; filename=ignored.bin\r\n\r\n";
        String suffix = "\r\n--fixture--\r\n";
        String source =
                prefix
                        + "a".repeat(Math.max(0, targetRawBytes - prefix.length() - suffix.length()))
                        + suffix;
        Base64.Encoder encoder =
                padded ? Base64.getUrlEncoder() : Base64.getUrlEncoder().withoutPadding();
        return new Message().setRaw(encoder.encodeToString(source.getBytes(StandardCharsets.UTF_8)));
    }
}

package kakeibo.contexts.imports.mail.infrastructure.gmail;

import com.google.api.services.gmail.model.Message;
import com.google.api.services.gmail.model.MessagePart;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Properties;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/** Decodes bounded Gmail MIME payloads into safe text-only values. */
@Component
public final class GmailMimeDecoder {

    static final int MAX_RAW_SOURCE_BYTES = 1024 * 1024;
    static final int MAX_DECODED_TEXT_BYTES = 256 * 1024;
    private static final Pattern HTML_TAG = Pattern.compile("(?s)<[^>]*>");
    private static final Session SHARED_SESSION = Session.getInstance(new Properties());

    /** Decodes text parts without resolving attachments, URLs, or remote resources. */
    DecodedMail decode(Message message) {
        try {
            List<String> plain = new ArrayList<>();
            List<String> html = new ArrayList<>();
            String subject = "";
            if (message.getRaw() != null) {
                byte[] raw = decodeBase64(message.getRaw(), MAX_RAW_SOURCE_BYTES);
                if (raw == null) return DecodedMail.empty();
                MimeMessage mime = new MimeMessage(SHARED_SESSION, new ByteArrayInputStream(raw));
                if (mime.getHeader("Content-Type") == null) return DecodedMail.empty();
                subject = mime.getSubject() == null ? "" : mime.getSubject();
                collectMimePart(mime, plain, html);
            } else if (message.getPayload() != null) {
                collectGmailPart(message.getPayload(), plain, html);
            }
            return new DecodedMail(subject, joinBounded(plain), joinBounded(html));
        } catch (Exception ignored) {
            return DecodedMail.empty();
        }
    }

    /** Traverses only MIME structure; text is read through the bounded stream helper. */
    private void collectMimePart(Part part, List<String> plain, List<String> html) throws Exception {
        if (Part.ATTACHMENT.equalsIgnoreCase(part.getDisposition())) return;
        if (part.isMimeType("multipart/*")) {
            Object content = part.getContent();
            if (!(content instanceof Multipart multipart)) return;
            for (int index = 0; index < multipart.getCount(); index++) {
                collectMimePart(multipart.getBodyPart(index), plain, html);
            }
            return;
        }
        if (part.isMimeType("text/plain")) {
            String text = readBoundedText(part);
            if (text != null) plain.add(text);
        } else if (part.isMimeType("text/html")) {
            String text = readBoundedText(part);
            if (text != null) html.add(stripHtml(text));
        }
    }

    /** Reads one decoded MIME text part without materializing bytes over the text cap. */
    private String readBoundedText(Part part) throws Exception {
        try (InputStream input = part.getInputStream();
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            for (int read; (read = input.read(buffer)) != -1; ) {
                total += read;
                if (total > MAX_DECODED_TEXT_BYTES) return null;
                output.write(buffer, 0, read);
            }
            return new String(output.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private void collectGmailPart(MessagePart part, List<String> plain, List<String> html) {
        if (part.getFilename() != null && !part.getFilename().isBlank()) return;
        if (part.getParts() != null)
            part.getParts().forEach(child -> collectGmailPart(child, plain, html));
        if (part.getBody() == null || part.getBody().getData() == null) return;
        byte[] bytes = decodeBase64(part.getBody().getData(), MAX_DECODED_TEXT_BYTES);
        if (bytes == null) return;
        String text = new String(bytes, StandardCharsets.UTF_8);
        if ("text/plain".equalsIgnoreCase(part.getMimeType())) plain.add(text);
        if ("text/html".equalsIgnoreCase(part.getMimeType())) html.add(stripHtml(text));
    }

    /** Streams URL-safe padded or unpadded base64 into a capped buffer without over-materializing. */
    private byte[] decodeBase64(String value, int limit) {
        try (InputStream encoded = new ByteArrayInputStream(value.getBytes(StandardCharsets.US_ASCII));
                InputStream decoded = Base64.getUrlDecoder().wrap(encoded);
                ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int total = 0;
            for (int read; (read = decoded.read(buffer)) != -1; ) {
                int accepted = Math.min(read, limit - total);
                if (accepted > 0) output.write(buffer, 0, accepted);
                total += read;
                if (total > limit) return null;
            }
            return output.toByteArray();
        } catch (IllegalArgumentException ignored) {
            return null;
        } catch (java.io.IOException ignored) {
            return null;
        }
    }

    /** Joins already-bounded parts while retaining a strict aggregate decoded-text limit. */
    private String joinBounded(List<String> values) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        for (String value : values) {
            if (value == null) continue;
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            if (output.size() + bytes.length > MAX_DECODED_TEXT_BYTES) break;
            output.writeBytes(bytes);
        }
        return output.toString(StandardCharsets.UTF_8);
    }

    private String stripHtml(String html) {
        return HTML_TAG.matcher(html).replaceAll(" ").replaceAll("\\s+", " ").trim();
    }

    /** Safe text projection of one MIME message. */
    record DecodedMail(String subject, String plainText, String sanitizedHtmlText) {
        static DecodedMail empty() {
            return new DecodedMail("", "", "");
        }
    }
}

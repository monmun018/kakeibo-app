package kakeibo.contexts.imports.mufg.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import kakeibo.contexts.imports.domain.source.BankSourceMode;
import kakeibo.contexts.imports.mufg.application.MufgImportService.MufgCommitItemRequest;
import kakeibo.contexts.imports.mufg.application.MufgImportService.TrustedPreviewRow;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Signs, compresses, verifies, and restores MUFG CSV preview tokens and derives deterministic
 * reservation ownership keys for idempotent batch commits.
 */
@Component
public class MufgPreviewTokenCodec {

    private static final long PREVIEW_TOKEN_TTL_MINUTES = 30;
    private static final int EXPECTED_TOKEN_PARTS = 7;
    private static final int USER_ID_PART_INDEX = 1;
    private static final int ACCOUNT_ID_PART_INDEX = 2;
    private static final int SOURCE_MODE_PART_INDEX = 3;
    private static final int EXPIRES_AT_PART_INDEX = 5;
    private static final int COMPRESSED_ROWS_PART_INDEX = 6;
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final byte[] tokenSecret;
    private final ObjectMapper objectMapper;

    /** Creates the preview token codec with the configured HMAC signing secret. */
    public MufgPreviewTokenCodec(
            @Value("${app.security.jwt.secret:dev-mufg-token-secret-change-me-32-bytes}")
                    String tokenSecret) {
        this.tokenSecret = tokenSecret.getBytes(StandardCharsets.UTF_8);
        this.objectMapper = new ObjectMapper().findAndRegisterModules();
    }

    /**
     * Generates a signed, GZIP-compressed preview token bound to the user, account, source mode, and
     * parsed preview rows.
     */
    public String generatePreviewToken(
            String previewId,
            UUID userId,
            UUID accountId,
            BankSourceMode sourceMode,
            int count,
            List<TrustedPreviewRow> trustedRows) {
        // Step 1: Compress trusted preview rows and assemble token payload
        long expiresAt =
                Instant.now().plus(PREVIEW_TOKEN_TTL_MINUTES, ChronoUnit.MINUTES).getEpochSecond();
        String compressedPayload = compressTrustedRows(trustedRows);
        String payload =
                previewId
                        + ":"
                        + userId
                        + ":"
                        + accountId
                        + ":"
                        + sourceMode.name()
                        + ":"
                        + count
                        + ":"
                        + expiresAt
                        + ":"
                        + compressedPayload;

        // Step 2: Sign payload with HMAC-SHA256 and Base64-URL encode
        String signature = sign(payload);
        return Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString((payload + ":" + signature).getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Verifies the HMAC signature, subject binding, source mode, and expiration of {@code token},
     * returning the restored trusted rows indexed by {@code rowId}.
     */
    public Map<String, TrustedPreviewRow> validateAndRestorePreview(
            String token, UUID userId, UUID accountId, BankSourceMode sourceMode) {
        try {
            // Step 1: Base64-decode token and verify HMAC signature in constant time
            String decoded = new String(Base64.getUrlDecoder().decode(token), StandardCharsets.UTF_8);
            int lastColon = decoded.lastIndexOf(':');
            if (lastColon <= 0) {
                throw new IllegalArgumentException("PREVIEW_TOKEN_INVALID: Malformed preview token");
            }
            String payload = decoded.substring(0, lastColon);
            String providedSig = decoded.substring(lastColon + 1);
            String expectedSig = sign(payload);
            if (!MessageDigest.isEqual(
                    expectedSig.getBytes(StandardCharsets.UTF_8),
                    providedSig.getBytes(StandardCharsets.UTF_8))) {
                throw new IllegalArgumentException("PREVIEW_TOKEN_INVALID: Token signature mismatch");
            }

            // Step 2: Validate token claims (subject, account, source mode, expiration)
            String[] parts = payload.split(":", EXPECTED_TOKEN_PARTS);
            if (parts.length != EXPECTED_TOKEN_PARTS) {
                throw new IllegalArgumentException("PREVIEW_TOKEN_INVALID: Malformed preview token parts");
            }
            if (!userId.toString().equals(parts[USER_ID_PART_INDEX])
                    || !accountId.toString().equals(parts[ACCOUNT_ID_PART_INDEX])) {
                throw new IllegalArgumentException("PREVIEW_TOKEN_INVALID: Token subject mismatch");
            }
            if (!sourceMode.name().equals(parts[SOURCE_MODE_PART_INDEX])) {
                throw new IllegalArgumentException("PREVIEW_TOKEN_INVALID: Token source mode mismatch");
            }
            long expiresAt = Long.parseLong(parts[EXPIRES_AT_PART_INDEX]);
            if (Instant.now().getEpochSecond() > expiresAt) {
                throw new IllegalArgumentException(
                        "PREVIEW_TOKEN_EXPIRED: Preview session expired, please re-upload");
            }

            // Step 3: Decompress and index trusted preview rows by rowId
            List<TrustedPreviewRow> rows = decompressTrustedRows(parts[COMPRESSED_ROWS_PART_INDEX]);
            Map<String, TrustedPreviewRow> map = new LinkedHashMap<>();
            for (TrustedPreviewRow r : rows) {
                map.put(r.rowId(), r);
            }
            return map;
        } catch (Exception e) {
            if (e instanceof IllegalArgumentException iae) {
                throw iae;
            }
            throw new IllegalArgumentException("PREVIEW_TOKEN_INVALID: " + e.getMessage(), e);
        }
    }

    /**
     * Derives stable Mongo reservation ownership for an idempotent retry of the same signed command.
     * Sorting prevents request transport order from changing ownership while the complete command
     * payload keeps distinct selections or overrides isolated.
     */
    public String deriveReservationOwner(
            String previewToken, String dedupeStrategyName, List<MufgCommitItemRequest> items) {
        try {
            List<MufgCommitItemRequest> canonicalItems =
                    items.stream().sorted(Comparator.comparing(MufgCommitItemRequest::rowId)).toList();
            String commandPayload = objectMapper.writeValueAsString(canonicalItems);
            return "mufg-commit-"
                    + sign(previewToken + ":" + dedupeStrategyName + ":" + commandPayload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to derive MUFG commit reservation ownership", ex);
        }
    }

    private String compressTrustedRows(List<TrustedPreviewRow> rows) {
        try {
            byte[] jsonBytes = objectMapper.writeValueAsBytes(rows);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (GZIPOutputStream gzos = new GZIPOutputStream(baos)) {
                gzos.write(jsonBytes);
            }
            return Base64.getUrlEncoder().withoutPadding().encodeToString(baos.toByteArray());
        } catch (Exception e) {
            throw new IllegalStateException("Could not compress preview state", e);
        }
    }

    private List<TrustedPreviewRow> decompressTrustedRows(String compressedBase64) {
        try {
            byte[] compressedBytes = Base64.getUrlDecoder().decode(compressedBase64);
            ByteArrayInputStream bais = new ByteArrayInputStream(compressedBytes);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            try (GZIPInputStream gzis = new GZIPInputStream(bais)) {
                gzis.transferTo(baos);
            }
            return objectMapper.readValue(
                    baos.toByteArray(),
                    objectMapper
                            .getTypeFactory()
                            .constructCollectionType(List.class, TrustedPreviewRow.class));
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "PREVIEW_TOKEN_INVALID: Could not restore preview state", e);
        }
    }

    private String sign(String data) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(tokenSecret, HMAC_ALGORITHM));
            byte[] signature = mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(signature);
        } catch (Exception e) {
            throw new IllegalStateException("Could not compute HMAC signature", e);
        }
    }
}

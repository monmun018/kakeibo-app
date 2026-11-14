package kakeibo.contexts.receipt.infrastructure.ocr;

import io.jsonwebtoken.Claims;
import java.time.Duration;
import java.util.UUID;
import kakeibo.contexts.receipt.application.port.ReceiptPreviewTokenCodec;
import kakeibo.platform.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Implements scoped receipt preview authorization with signed JWT claims. */
@Component
@RequiredArgsConstructor
public class JwtReceiptPreviewTokenCodec implements ReceiptPreviewTokenCodec {
    private final JwtService jwtService;

    @Override
    public String generate(UUID userId, UUID receiptId, Duration ttl) {
        return jwtService.generateReceiptPreviewToken(userId, receiptId, ttl);
    }

    @Override
    public PreviewClaims parse(String token) {
        Claims claims = jwtService.parseReceiptPreviewClaims(token);
        return new PreviewClaims(
                UUID.fromString(claims.getSubject()), UUID.fromString(claims.get("rid", String.class)));
    }
}

package kakeibo.platform.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Issues and verifies HMAC-SHA256 JWT tokens for access, refresh, and receipt-preview flows. */
@Component
public class JwtService {

    private final SecretKey secretKey;
    private final long accessExpirationSeconds;
    private final long refreshExpirationSeconds;
    private final Clock clock;

    @Autowired
    public JwtService(
            @Value("${app.security.jwt.secret}") String secret,
            @Value("${app.security.jwt.access-expiration-seconds}") long accessExpirationSeconds,
            @Value("${app.security.jwt.refresh-expiration-seconds}") long refreshExpirationSeconds) {
        this(secret, accessExpirationSeconds, refreshExpirationSeconds, Clock.systemUTC());
    }

    public JwtService(
            String secret, long accessExpirationSeconds, long refreshExpirationSeconds, Clock clock) {
        byte[] keyBytes = sha256(secret);
        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
        this.accessExpirationSeconds = accessExpirationSeconds;
        this.refreshExpirationSeconds = refreshExpirationSeconds;
        this.clock = clock;
    }

    public String generateAccessToken(UUID userId, String email) {
        return generateAccessToken(userId, email, "USER");
    }

    public String generateAccessToken(UUID userId, String email, String role) {
        return createToken(
                userId,
                email,
                role,
                "access",
                null,
                null,
                null,
                clock.instant().plusSeconds(accessExpirationSeconds));
    }

    public String generateRefreshToken(UUID userId, String email, UUID jti) {
        return generateRefreshToken(userId, email, "USER", jti);
    }

    public String generateRefreshToken(UUID userId, String email, String role, UUID jti) {
        return createToken(
                userId,
                email,
                role,
                "refresh",
                jti,
                null,
                null,
                clock.instant().plusSeconds(refreshExpirationSeconds));
    }

    public String generateRefreshToken(
            UUID userId,
            String email,
            String role,
            UUID jti,
            UUID familyId,
            int generation,
            Instant expiresAt) {
        return createToken(userId, email, role, "refresh", jti, familyId, generation, expiresAt);
    }

    public Claims parseAccessClaims(String token) {
        Claims claims = parse(token);
        if (!"access".equals(claims.get("typ", String.class))) {
            throw new IllegalArgumentException("Invalid token type");
        }
        return claims;
    }

    public Claims parseRefreshClaims(String token) {
        Claims claims = parse(token);
        if (!"refresh".equals(claims.get("typ", String.class))) {
            throw new IllegalArgumentException("Invalid token type");
        }
        return claims;
    }

    public String generateReceiptPreviewToken(UUID userId, UUID receiptId, Duration ttl) {
        Instant now = clock.instant();
        Instant expiry = now.plus(ttl);
        Map<String, Object> claims = new HashMap<>();
        claims.put("rid", receiptId.toString());
        return Jwts.builder()
                .setSubject(userId.toString())
                .claim("typ", "receipt_preview")
                .addClaims(claims)
                .setIssuedAt(Date.from(now))
                .setExpiration(Date.from(expiry))
                .signWith(secretKey)
                .compact();
    }

    public Claims parseReceiptPreviewClaims(String token) {
        Claims claims = parse(token);
        if (!"receipt_preview".equals(claims.get("typ", String.class))) {
            throw new IllegalArgumentException("Invalid token type");
        }
        return claims;
    }

    private Claims parse(String token) {
        return Jwts.parserBuilder()
                .setClock(() -> Date.from(clock.instant()))
                .setSigningKey(secretKey)
                .build()
                .parseClaimsJws(token)
                .getBody();
    }

    private byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private String createToken(
            UUID userId,
            String email,
            String role,
            String type,
            UUID jti,
            UUID familyId,
            Integer generation,
            Instant expiry) {
        Instant now = clock.instant();
        return Jwts.builder()
                .setSubject(userId.toString())
                .claim("email", email)
                .claim("role", role)
                .claim("typ", type)
                .claim("jti", jti != null ? jti.toString() : null)
                .claim("fid", familyId != null ? familyId.toString() : null)
                .claim("gen", generation)
                .setIssuedAt(Date.from(now))
                .setExpiration(Date.from(expiry))
                .signWith(secretKey)
                .compact();
    }
}

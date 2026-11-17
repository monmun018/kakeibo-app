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

    /** Hard ceiling for access-token lifetime (15 minutes) across all session policies. */
    public static final long MAX_ACCESS_EXPIRATION_SECONDS = 900L;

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

    /**
     * Initializes the HMAC signing key derived from {@code secret}, token lifetimes, and the
     * {@link Clock} used for issuance and expiration checks.
     */
    public JwtService(
            String secret, long accessExpirationSeconds, long refreshExpirationSeconds, Clock clock) {
        byte[] keyBytes = sha256(secret);
        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
        this.accessExpirationSeconds = Math.min(accessExpirationSeconds, MAX_ACCESS_EXPIRATION_SECONDS);
        this.refreshExpirationSeconds = refreshExpirationSeconds;
        this.clock = clock;
    }

    /** Issues an {@code access} JWT with default {@code USER} role using configured access TTL. */
    public String generateAccessToken(UUID userId, String email) {
        return generateAccessToken(userId, email, "USER");
    }

    /** Issues an {@code access} JWT for the given user and role using configured access TTL. */
    public String generateAccessToken(UUID userId, String email, String role) {
        return generateAccessToken(userId, email, role, null, null);
    }

    /** Issues an {@code access} JWT bound to a session {@code familyId}. */
    public String generateAccessToken(UUID userId, String email, String role, UUID familyId) {
        return generateAccessToken(userId, email, role, familyId, null);
    }

    /**
     * Issues an {@code access} JWT bound to {@code familyId} with expiry capped at both the
     * 15-minute access limit and {@code maxExpiresAt} (remaining session lifetime).
     */
    public String generateAccessToken(
            UUID userId, String email, String role, UUID familyId, Instant maxExpiresAt) {
        Instant now = clock.instant();
        Instant candidateExpiry = now.plusSeconds(accessExpirationSeconds);
        Instant effectiveExpiry =
                maxExpiresAt != null && maxExpiresAt.isBefore(candidateExpiry)
                        ? maxExpiresAt
                        : candidateExpiry;
        return createToken(userId, email, role, "access", null, familyId, null, effectiveExpiry);
    }

    /** Issues a {@code refresh} JWT with default {@code USER} role and unique token ID {@code jti}. */
    public String generateRefreshToken(UUID userId, String email, UUID jti) {
        return generateRefreshToken(userId, email, "USER", jti);
    }

    /** Issues a {@code refresh} JWT for the given user, role, and token ID {@code jti}. */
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

    /** Issues a {@code refresh} JWT bound to a rotation {@code familyId}, {@code generation}, and explicit expiry. */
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

    /** Verifies signature/expiry and enforces {@code typ=access}, throwing {@link IllegalArgumentException} otherwise. */
    public Claims parseAccessClaims(String token) {
        Claims claims = parse(token);
        if (!"access".equals(claims.get("typ", String.class))) {
            throw new IllegalArgumentException("Invalid token type");
        }
        return claims;
    }

    /** Verifies signature/expiry and enforces {@code typ=refresh}, throwing {@link IllegalArgumentException} otherwise. */
    public Claims parseRefreshClaims(String token) {
        Claims claims = parse(token);
        if (!"refresh".equals(claims.get("typ", String.class))) {
            throw new IllegalArgumentException("Invalid token type");
        }
        return claims;
    }

    /** Issues a short-lived {@code receipt_preview} JWT scoped to {@code userId} and {@code receiptId} with {@code ttl}. */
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

    /** Verifies signature/expiry and enforces {@code typ=receipt_preview}, throwing {@link IllegalArgumentException} otherwise. */
    public Claims parseReceiptPreviewClaims(String token) {
        Claims claims = parse(token);
        if (!"receipt_preview".equals(claims.get("typ", String.class))) {
            throw new IllegalArgumentException("Invalid token type");
        }
        return claims;
    }

    /** Verifies HMAC signature and standard time claims against {@code clock}; callers validate {@code typ}. */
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

package kakeibo.contexts.identity.reauth.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.identity.auth.application.PasswordHasher;
import kakeibo.contexts.identity.auth.application.RefreshTokenRepository;
import kakeibo.contexts.identity.reauth.application.ReauthRepository.LockedChallenge;
import kakeibo.contexts.identity.reauth.application.ReauthRepository.NewChallenge;
import kakeibo.contexts.identity.reauth.application.ReauthRepository.NewProof;
import kakeibo.contexts.identity.user.domain.IdentityUser;
import kakeibo.contexts.identity.user.domain.IdentityUserRepository;
import kakeibo.platform.mail.TransactionalEmailSender;
import kakeibo.platform.security.AccessTokenSessionValidator;
import kakeibo.platform.security.ReauthAction;
import kakeibo.platform.security.ReauthRequiredException;
import kakeibo.platform.security.ReauthTargetHasher;
import kakeibo.platform.security.ReauthTokenFamilyRequiredException;
import kakeibo.platform.security.ReauthVerifier;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Coordinates password and Google-only email OTP step-up verification, single-use proof issuance,
 * and atomic proof consumption bound to user, session family, action, and target.
 */
@Service
public class ReauthService implements ReauthVerifier {

    private static final String METHOD_PASSWORD = "PASSWORD";
    private static final String METHOD_EMAIL_OTP = "EMAIL_OTP";
    private static final String PROOF_HASH_PREFIX = "reauth-proof:v1:";
    private static final String CODE_HASH_PREFIX = "reauth-code:v1:";
    private static final int PROOF_TOKEN_BYTES = 32;
    private static final int OTP_BOUND = 1_000_000;

    private final IdentityUserRepository users;
    private final RefreshTokenRepository refreshTokens;
    private final AccessTokenSessionValidator sessionValidator;
    private final ReauthRepository reauthRepository;
    private final PasswordHasher passwordHasher;
    private final TransactionalEmailSender emailSender;
    private final ReauthRateLimiter rateLimiter;
    private final Duration challengeTtl;
    private final Duration proofTtl;
    private final int maxAttempts;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

    /** Creates the production re-authentication service from configured TTL and attempt limits. */
    @Autowired
    public ReauthService(
            IdentityUserRepository users,
            RefreshTokenRepository refreshTokens,
            AccessTokenSessionValidator sessionValidator,
            ReauthRepository reauthRepository,
            PasswordHasher passwordHasher,
            TransactionalEmailSender emailSender,
            ReauthRateLimiter rateLimiter,
            @Value("${app.security.reauth.challenge-ttl-seconds:300}") long challengeTtlSeconds,
            @Value("${app.security.reauth.proof-ttl-seconds:300}") long proofTtlSeconds,
            @Value("${app.security.reauth.max-attempts:5}") int maxAttempts) {
        this(
                users,
                refreshTokens,
                sessionValidator,
                reauthRepository,
                passwordHasher,
                emailSender,
                rateLimiter,
                Duration.ofSeconds(challengeTtlSeconds),
                Duration.ofSeconds(proofTtlSeconds),
                maxAttempts,
                Clock.systemUTC());
    }

    /** Creates a re-authentication service with an explicit clock for deterministic tests. */
    ReauthService(
            IdentityUserRepository users,
            RefreshTokenRepository refreshTokens,
            AccessTokenSessionValidator sessionValidator,
            ReauthRepository reauthRepository,
            PasswordHasher passwordHasher,
            TransactionalEmailSender emailSender,
            ReauthRateLimiter rateLimiter,
            Duration challengeTtl,
            Duration proofTtl,
            int maxAttempts,
            Clock clock) {
        this.users = users;
        this.refreshTokens = refreshTokens;
        this.sessionValidator = sessionValidator;
        this.reauthRepository = reauthRepository;
        this.passwordHasher = passwordHasher;
        this.emailSender = emailSender;
        this.rateLimiter = rateLimiter;
        this.challengeTtl = challengeTtl;
        this.proofTtl = proofTtl;
        this.maxAttempts = maxAttempts;
        this.clock = clock;
    }

    /** Verifies the current password and issues a 5-minute single-use proof bound to action and target. */
    @Transactional(
            noRollbackFor = {
                InvalidReauthCredentialException.class,
                ReauthMethodNotAllowedException.class
            })
    public IssuedProof verifyPassword(
            UUID userId,
            UUID familyId,
            String password,
            ReauthAction action,
            String target,
            String clientIp,
            String correlationId) {
        Instant now = requireActiveSession(userId, familyId);
        IdentityUser user = loadUser(userId);
        if (user.passwordHash() == null) {
            throw new ReauthMethodNotAllowedException(
                    "Password verification is unavailable for Google-only accounts");
        }
        rateLimiter.checkVerificationAllowed(userId, clientIp);
        if (password == null
                || password.isBlank()
                || !passwordHasher.matches(password, user.passwordHash())) {
            rateLimiter.recordVerificationFailure(userId, clientIp);
            recordEvent(userId, familyId, "reauth_failed", "invalid_password", action, correlationId);
            throw new InvalidReauthCredentialException(
                    "REAUTH_INVALID_PASSWORD", "Current password is incorrect");
        }
        rateLimiter.resetVerificationFailures(userId);
        String normalizedTarget = normalizeTarget(action, target);
        IssuedProof proof =
                issueProof(userId, familyId, action, normalizedTarget, METHOD_PASSWORD, now);
        recordEvent(userId, familyId, "reauth_verified", "password", action, correlationId);
        return proof;
    }

    /** Sends a 5-minute one-time verification code to the linked email of a Google-only account. */
    @Transactional
    public EmailChallengeResult sendEmailChallenge(
            UUID userId,
            UUID familyId,
            ReauthAction action,
            String target,
            String clientIp,
            String correlationId) {
        Instant now = requireActiveSession(userId, familyId);
        IdentityUser user = loadUser(userId);
        if (user.passwordHash() != null) {
            throw new ReauthMethodNotAllowedException(
                    "Email challenge is reserved for accounts without a password");
        }
        Instant resendAvailableAt = rateLimiter.reserveChallengeSend(userId, clientIp);
        String normalizedTarget = normalizeTarget(action, target);
        String targetHash = ReauthTargetHasher.hashTarget(action, normalizedTarget);
        String code = generateSixDigitCode();
        Instant expiresAt = now.plus(challengeTtl);

        UUID challengeId =
                reauthRepository.createChallenge(
                        new NewChallenge(
                                userId,
                                familyId,
                                action.name(),
                                targetHash,
                                hashCode(userId, familyId, action, targetHash, code),
                                maxAttempts,
                                now,
                                expiresAt));

        emailSender.send(
                user.email(),
                "Kakeibo verification code",
                "Your Kakeibo security verification code is: "
                        + code
                        + "\n\nThis code expires in 5 minutes and only authorizes your current action.");

        recordEvent(userId, familyId, "reauth_challenge_sent", "email_otp", action, correlationId);
        return new EmailChallengeResult(
                challengeId, expiresAt, resendAvailableAt, maskEmail(user.email()));
    }

    /** Verifies a 6-digit email challenge code and issues a 5-minute single-use proof. */
    @Transactional(
            noRollbackFor = {
                InvalidReauthCredentialException.class,
                ReauthMethodNotAllowedException.class
            })
    public IssuedProof verifyEmailChallenge(
            UUID userId,
            UUID familyId,
            ReauthAction action,
            String target,
            String code,
            String clientIp,
            String correlationId) {
        Instant now = requireActiveSession(userId, familyId);
        IdentityUser user = loadUser(userId);
        if (user.passwordHash() != null) {
            throw new ReauthMethodNotAllowedException(
                    "Email challenge is reserved for accounts without a password");
        }
        rateLimiter.checkVerificationAllowed(userId, clientIp);
        String normalizedTarget = normalizeTarget(action, target);
        String targetHash = ReauthTargetHasher.hashTarget(action, normalizedTarget);

        LockedChallenge challenge =
                reauthRepository
                        .lockLatestOpenChallenge(userId, familyId, action.name(), targetHash)
                        .orElseThrow(
                                () -> {
                                    rateLimiter.recordVerificationFailure(userId, clientIp);
                                    recordEvent(
                                            userId,
                                            familyId,
                                            "reauth_failed",
                                            "challenge_missing",
                                            action,
                                            correlationId);
                                    return new InvalidReauthCredentialException(
                                            "REAUTH_CHALLENGE_EXPIRED",
                                            "Verification code is missing or expired");
                                });

        if (!now.isBefore(challenge.expiresAt())) {
            reauthRepository.recordFailedAttempt(challenge.id(), challenge.attemptCount(), now);
            rateLimiter.recordVerificationFailure(userId, clientIp);
            recordEvent(userId, familyId, "reauth_failed", "challenge_expired", action, correlationId);
            throw new InvalidReauthCredentialException(
                    "REAUTH_CHALLENGE_EXPIRED", "Verification code has expired");
        }

        String suppliedCode = code == null ? "" : code.trim();
        String expectedHash = challenge.codeHash();
        String suppliedHash = hashCode(userId, familyId, action, targetHash, suppliedCode);
        if (suppliedCode.isEmpty()
                || !MessageDigest.isEqual(
                        expectedHash.getBytes(StandardCharsets.UTF_8),
                        suppliedHash.getBytes(StandardCharsets.UTF_8))) {
            int nextAttempts = challenge.attemptCount() + 1;
            Instant invalidatedAt = nextAttempts >= challenge.maxAttempts() ? now : null;
            reauthRepository.recordFailedAttempt(challenge.id(), nextAttempts, invalidatedAt);
            rateLimiter.recordVerificationFailure(userId, clientIp);
            recordEvent(
                    userId,
                    familyId,
                    "reauth_failed",
                    invalidatedAt != null ? "challenge_attempts_exhausted" : "invalid_code",
                    action,
                    correlationId);
            throw new InvalidReauthCredentialException(
                    invalidatedAt != null ? "REAUTH_CHALLENGE_EXHAUSTED" : "REAUTH_INVALID_CODE",
                    invalidatedAt != null
                            ? "Too many incorrect codes; request a new code"
                            : "Verification code is incorrect");
        }

        reauthRepository.markChallengeVerified(challenge.id(), now);
        rateLimiter.resetVerificationFailures(userId);
        IssuedProof proof =
                issueProof(userId, familyId, action, normalizedTarget, METHOD_EMAIL_OTP, now);
        recordEvent(userId, familyId, "reauth_verified", "email_otp", action, correlationId);
        return proof;
    }

    @Override
    @Transactional
    public void consumeProofOrRequireReauth(
            UUID userId,
            UUID familyId,
            String rawProofToken,
            ReauthAction action,
            String target,
            String correlationId) {
        if (familyId == null) {
            throw new ReauthTokenFamilyRequiredException();
        }
        Instant now = clock.instant();
        if (!sessionValidator.isSessionActive(userId, familyId, now)) {
            throw new ReauthTokenFamilyRequiredException();
        }
        IdentityUser user = loadUser(userId);
        String normalizedTarget = normalizeTarget(action, target);
        String targetHash = ReauthTargetHasher.hashTarget(action, normalizedTarget);

        if (rawProofToken != null && !rawProofToken.isBlank()) {
            String proofHash = hashProof(rawProofToken.trim());
            boolean consumed =
                    reauthRepository.consumeValidProof(
                            proofHash, userId, familyId, action.name(), targetHash, now);
            if (consumed) {
                recordEvent(
                        userId, familyId, "reauth_proof_consumed", "consumed", action, correlationId);
                return;
            }
            recordEvent(
                    userId, familyId, "reauth_failed", "proof_rejected", action, correlationId);
        }

        List<String> allowedMethods =
                user.passwordHash() != null ? List.of(METHOD_PASSWORD) : List.of(METHOD_EMAIL_OTP);
        String reason =
                (rawProofToken == null || rawProofToken.isBlank())
                        ? "proof_missing"
                        : "proof_invalid_or_expired";
        throw new ReauthRequiredException(
                action, normalizedTarget, allowedMethods, maskEmail(user.email()), reason);
    }

    private Instant requireActiveSession(UUID userId, UUID familyId) {
        if (familyId == null) {
            throw new ReauthTokenFamilyRequiredException();
        }
        Instant now = clock.instant();
        if (!sessionValidator.isSessionActive(userId, familyId, now)) {
            throw new ReauthTokenFamilyRequiredException();
        }
        return now;
    }

    private IdentityUser loadUser(UUID userId) {
        return users.findById(userId).orElseThrow(() -> new NotFoundException("User not found"));
    }

    private IssuedProof issueProof(
            UUID userId,
            UUID familyId,
            ReauthAction action,
            String normalizedTarget,
            String method,
            Instant now) {
        byte[] randomBytes = new byte[PROOF_TOKEN_BYTES];
        secureRandom.nextBytes(randomBytes);
        String rawProofToken = java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(randomBytes);
        Instant expiresAt = now.plus(proofTtl);
        String targetHash = ReauthTargetHasher.hashTarget(action, normalizedTarget);

        reauthRepository.createProof(
                new NewProof(
                        userId,
                        familyId,
                        action.name(),
                        targetHash,
                        hashProof(rawProofToken),
                        method,
                        now,
                        expiresAt));
        return new IssuedProof(rawProofToken, expiresAt, action, normalizedTarget);
    }

    private String normalizeTarget(ReauthAction action, String target) {
        return switch (action) {
            case CHANGE_PASSWORD -> ReauthTargetHasher.normalizeTarget(target, "users:me:password");
            case CREATE_BACKUP_EXPORT -> ReauthTargetHasher.normalizeTarget(target, "export:backup");
            case REVOKE_ALL_SESSIONS -> ReauthTargetHasher.normalizeTarget(target, "sessions:revoke-all");
            case CREATE_TRANSACTION_EXPORT,
                    DOWNLOAD_EXPORT_FILE,
                    COMMIT_RESTORE,
                    REVOKE_SESSION -> {
                if (target == null || target.isBlank()) {
                    throw new IllegalArgumentException("Target is required for action " + action.name());
                }
                yield target.trim();
            }
        };
    }

    private String generateSixDigitCode() {
        int value = secureRandom.nextInt(OTP_BOUND);
        return String.format("%06d", value);
    }

    private String hashCode(
            UUID userId, UUID familyId, ReauthAction action, String targetHash, String code) {
        return sha256Hex(
                CODE_HASH_PREFIX
                        + userId
                        + ":"
                        + familyId
                        + ":"
                        + action.name()
                        + ":"
                        + targetHash
                        + ":"
                        + code);
    }

    private String hashProof(String rawProofToken) {
        return sha256Hex(PROOF_HASH_PREFIX + rawProofToken);
    }

    private static String sha256Hex(String material) {
        try {
            byte[] digest =
                    MessageDigest.getInstance("SHA-256").digest(material.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private void recordEvent(
            UUID userId,
            UUID familyId,
            String eventType,
            String reason,
            ReauthAction action,
            String correlationId) {
        refreshTokens.recordSecurityEvent(
                userId,
                familyId,
                eventType,
                reason,
                correlationId,
                "{\"action\":\"" + action.name() + "\"}");
    }

    /** Masks the local part of an email address for UI hints without exposing sensitive data. */
    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return "***";
        }
        int at = email.indexOf('@');
        if (at <= 1) {
            return "***" + (at >= 0 ? email.substring(at) : "");
        }
        return email.charAt(0) + "***" + email.substring(at);
    }

    /** Issued single-use proof token returned to BFF (held server-side, never returned to browser). */
    public record IssuedProof(
            String proofToken, Instant expiresAt, ReauthAction action, String target) {}

    /** Metadata returned after issuing a one-time email verification challenge. */
    public record EmailChallengeResult(
            UUID challengeId, Instant expiresAt, Instant resendAvailableAt, String emailHint) {}
}

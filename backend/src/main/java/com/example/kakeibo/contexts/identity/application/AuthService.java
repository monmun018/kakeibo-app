package com.example.kakeibo.contexts.identity.application;

import com.example.kakeibo.contexts.identity.application.AuthApplicationService.AuthResult;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.ForgotPasswordCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.ForgotPasswordResult;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.GoogleLoginCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.LoginCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.RefreshCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.RegisterCommand;
import com.example.kakeibo.contexts.identity.application.AuthApplicationService.ResetPasswordCommand;
import com.example.kakeibo.contexts.identity.application.port.DefaultCategoryProvisioningPort;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort.IdentityUser;
import com.example.kakeibo.contexts.identity.application.port.PasswordResetTokenStorePort;
import com.example.kakeibo.contexts.identity.application.port.PasswordResetTokenStorePort.StoredPasswordResetToken;
import com.example.kakeibo.platform.security.GoogleIdTokenVerifier;
import com.example.kakeibo.platform.security.GoogleIdTokenVerifier.GoogleIdentity;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService {

    private final IdentityUserAccessPort identityUserAccessPort;
    private final DefaultCategoryProvisioningPort defaultCategoryProvisioningPort;
    private final PasswordEncoder passwordEncoder;
    private final GoogleIdTokenVerifier googleIdTokenVerifier;
    private final RefreshTokenRotationService refreshTokenRotationService;
    private final PasswordResetTokenStorePort passwordResetTokenStorePort;
    private final boolean exposeResetToken;

    public AuthService(
            IdentityUserAccessPort identityUserAccessPort,
            DefaultCategoryProvisioningPort defaultCategoryProvisioningPort,
            PasswordEncoder passwordEncoder,
            GoogleIdTokenVerifier googleIdTokenVerifier,
            RefreshTokenRotationService refreshTokenRotationService,
            PasswordResetTokenStorePort passwordResetTokenStorePort,
            @Value("${app.security.password-reset.expose-token:false}") boolean exposeResetToken) {
        this.identityUserAccessPort = identityUserAccessPort;
        this.defaultCategoryProvisioningPort = defaultCategoryProvisioningPort;
        this.passwordEncoder = passwordEncoder;
        this.googleIdTokenVerifier = googleIdTokenVerifier;
        this.refreshTokenRotationService = refreshTokenRotationService;
        this.passwordResetTokenStorePort = passwordResetTokenStorePort;
        this.exposeResetToken = exposeResetToken;
    }

    @Transactional
    public AuthResult register(RegisterCommand command) {
        if (identityUserAccessPort.findByEmail(command.email()).isPresent()) {
            throw new IllegalArgumentException("Email already registered");
        }
        if (command.password().length() < 6) {
            throw new IllegalArgumentException("Password too short");
        }
        OffsetDateTime now = OffsetDateTime.now();
        IdentityUser user = identityUserAccessPort.save(new IdentityUser(
                null,
                command.email(),
                command.name(),
                passwordEncoder.encode(command.password()),
                null,
                "USER",
                "VND",
                now,
                now));
        defaultCategoryProvisioningPort.provisionDefaults(user.id(), command.locale());
        return issueTokens(user);
    }

    @Transactional
    public AuthResult login(LoginCommand command) {
        enforceRateLimit(command.email());
        IdentityUser user = identityUserAccessPort.findByEmail(command.email())
                .orElseThrow(() -> new IllegalArgumentException("Invalid credentials"));
        if (!passwordEncoder.matches(command.password(), user.passwordHash())) {
            throw new IllegalArgumentException("Invalid credentials");
        }
        return issueTokens(user);
    }

    @Transactional
    public AuthResult googleLogin(GoogleLoginCommand command) {
        GoogleIdentity googleIdentity = googleIdTokenVerifier.verify(command.idToken());
        IdentityUser user = identityUserAccessPort.findByGoogleSubject(googleIdentity.subject())
                .orElseGet(() -> findOrCreateGoogleUser(googleIdentity, command.locale()));
        return issueTokens(user);
    }

    @Transactional
    public AuthResult refresh(RefreshCommand command) {
        return toAuthResult(refreshTokenRotationService.rotate(
                command.refreshToken(), command.rotationRequestId(), command.correlationId()));
    }

    @Transactional
    public void logout(AuthApplicationService.LogoutCommand command) {
        if (command.refreshToken() == null || command.refreshToken().isBlank()) {
            return;
        }
        refreshTokenRotationService.revokeFamily(command.refreshToken(), "logout", null);
    }

    @Transactional
    public ForgotPasswordResult forgotPassword(ForgotPasswordCommand command) {
        var maybeUser = identityUserAccessPort.findByEmail(command.email());
        if (maybeUser.isEmpty()) {
            return new ForgotPasswordResult(null);
        }
        IdentityUser user = maybeUser.get();
        passwordResetTokenStorePort.expireOld(user.id(), OffsetDateTime.now(ZoneOffset.UTC));
        String token = UUID.randomUUID().toString();
        passwordResetTokenStorePort.save(new StoredPasswordResetToken(
                null,
                user.id(),
                token,
                OffsetDateTime.now(ZoneOffset.UTC).plusHours(1),
                false,
                OffsetDateTime.now(ZoneOffset.UTC)));
        return new ForgotPasswordResult(exposeResetToken ? token : null);
    }

    @Transactional
    public void resetPassword(ResetPasswordCommand command) {
        StoredPasswordResetToken token = passwordResetTokenStorePort
                .findByToken(command.token())
                .orElseThrow(() -> new IllegalArgumentException("Invalid reset token"));
        if (token.used() || token.expiresAt().isBefore(OffsetDateTime.now(ZoneOffset.UTC))) {
            throw new IllegalArgumentException("Reset token expired or used");
        }
        IdentityUser user = identityUserAccessPort.findById(token.userId())
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        identityUserAccessPort.save(new IdentityUser(
                user.id(),
                user.email(),
                user.name(),
                passwordEncoder.encode(command.newPassword()),
                user.googleSubject(),
                user.role(),
                user.baseCurrency(),
                user.createdAt(),
                OffsetDateTime.now()));
        passwordResetTokenStorePort.save(new StoredPasswordResetToken(
                token.id(),
                token.userId(),
                token.token(),
                token.expiresAt(),
                true,
                token.createdAt()));
    }

    private AuthResult issueTokens(IdentityUser user) {
        return toAuthResult(refreshTokenRotationService.createFamily(user));
    }

    private AuthResult toAuthResult(RefreshTokenRotationService.IssuedTokenSet issued) {
        return new AuthResult(
                issued.userId(),
                issued.accessToken(),
                issued.refreshToken(),
                issued.tokenType(),
                issued.familyId(),
                issued.generation(),
                issued.accessTokenExpiresAt(),
                issued.idleExpiresAt(),
                issued.idleExpiresAt(),
                issued.absoluteExpiresAt());
    }

    private IdentityUser findOrCreateGoogleUser(GoogleIdentity googleIdentity, String locale) {
        OffsetDateTime now = OffsetDateTime.now();
        return identityUserAccessPort.findByEmail(googleIdentity.email())
                .map(existing -> linkGoogleSubject(existing, googleIdentity.subject()))
                .orElseGet(() -> createGoogleUser(googleIdentity, locale, now));
    }

    private IdentityUser linkGoogleSubject(IdentityUser existing, String googleSubject) {
        if (existing.googleSubject() != null && !existing.googleSubject().equals(googleSubject)) {
            throw new IllegalArgumentException("Account is already linked to a different Google identity");
        }
        if (googleSubject.equals(existing.googleSubject())) {
            return existing;
        }
        return identityUserAccessPort.save(new IdentityUser(
                existing.id(),
                existing.email(),
                existing.name(),
                existing.passwordHash(),
                googleSubject,
                existing.role(),
                existing.baseCurrency(),
                existing.createdAt(),
                OffsetDateTime.now()));
    }

    private IdentityUser createGoogleUser(GoogleIdentity googleIdentity, String locale, OffsetDateTime now) {
        IdentityUser created = identityUserAccessPort.save(new IdentityUser(
                null,
                googleIdentity.email(),
                googleIdentity.name(),
                null,
                googleIdentity.subject(),
                "USER",
                "VND",
                now,
                now));
        defaultCategoryProvisioningPort.provisionDefaults(created.id(), locale);
        return created;
    }

    // simple in-memory rate limit per email
    private final java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicInteger> attempts =
            new java.util.concurrent.ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentHashMap<String, OffsetDateTime> windowStart =
            new java.util.concurrent.ConcurrentHashMap<>();
    private static final int MAX_ATTEMPTS = 5;
    private static final long WINDOW_MINUTES = 10;

    private void enforceRateLimit(String email) {
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        windowStart.putIfAbsent(email, now);
        attempts.putIfAbsent(email, new java.util.concurrent.atomic.AtomicInteger(0));
        OffsetDateTime start = windowStart.get(email);
        if (start.plusMinutes(WINDOW_MINUTES).isBefore(now)) {
            windowStart.put(email, now);
            attempts.get(email).set(0);
        }
        int count = attempts.get(email).incrementAndGet();
        if (count > MAX_ATTEMPTS) {
            throw new IllegalArgumentException("Too many login attempts. Please try again later.");
        }
    }
}

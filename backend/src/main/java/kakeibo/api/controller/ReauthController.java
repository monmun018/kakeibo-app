package kakeibo.api.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import kakeibo.api.contract.auth.ReauthDtos.EmailReauthChallengeResponse;
import kakeibo.api.contract.auth.ReauthDtos.ReauthProofResponse;
import kakeibo.api.contract.auth.ReauthDtos.SendEmailReauthChallengeRequest;
import kakeibo.api.contract.auth.ReauthDtos.VerifyEmailReauthChallengeRequest;
import kakeibo.api.contract.auth.ReauthDtos.VerifyPasswordReauthRequest;
import kakeibo.contexts.identity.reauth.application.ReauthService;
import kakeibo.contexts.identity.reauth.application.ReauthService.EmailChallengeResult;
import kakeibo.contexts.identity.reauth.application.ReauthService.IssuedProof;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.observability.RequestCorrelationFilter;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Authenticated REST boundary issuing step-up re-authentication challenges and proofs. */
@RestController
@RequestMapping("/reauth")
public class ReauthController {

    private static final String BFF_SECRET_HEADER = "X-BFF-Secret";
    private static final String BFF_CLIENT_IP_HEADER = "X-BFF-Client-IP";

    private final ReauthService reauthService;
    private final String bffSharedSecret;

    /** Creates the step-up re-authentication controller. */
    public ReauthController(
            ReauthService reauthService,
            @Value("${app.security.bff.shared-secret}") String bffSharedSecret) {
        this.reauthService = reauthService;
        this.bffSharedSecret = bffSharedSecret;
    }

    /** Verifies the caller's current password and issues a single-use step-up proof. */
    @PostMapping("/verify-password")
    @MutationAction("reauth.verify_password")
    public ResponseEntity<ReauthProofResponse> verifyPassword(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody VerifyPasswordReauthRequest request,
            @RequestHeader(name = BFF_SECRET_HEADER, required = false) String bffSecret,
            @RequestHeader(name = BFF_CLIENT_IP_HEADER, required = false) String bffClientIp,
            HttpServletRequest servletRequest) {
        IssuedProof proof =
                reauthService.verifyPassword(
                        principal.id(),
                        principal.familyId(),
                        request.currentPassword(),
                        request.action(),
                        request.target(),
                        resolveClientIp(bffSecret, bffClientIp, servletRequest),
                        correlationId(servletRequest));
        return ResponseEntity.ok(toProofResponse(proof));
    }

    /** Sends a one-time 6-digit verification code to a Google-only account's linked email. */
    @PostMapping("/challenges/email")
    @MutationAction("reauth.send_email_challenge")
    public ResponseEntity<EmailReauthChallengeResponse> sendEmailChallenge(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody SendEmailReauthChallengeRequest request,
            @RequestHeader(name = BFF_SECRET_HEADER, required = false) String bffSecret,
            @RequestHeader(name = BFF_CLIENT_IP_HEADER, required = false) String bffClientIp,
            HttpServletRequest servletRequest) {
        EmailChallengeResult challenge =
                reauthService.sendEmailChallenge(
                        principal.id(),
                        principal.familyId(),
                        request.action(),
                        request.target(),
                        resolveClientIp(bffSecret, bffClientIp, servletRequest),
                        correlationId(servletRequest));
        return ResponseEntity.ok(
                new EmailReauthChallengeResponse(
                        challenge.challengeId(),
                        challenge.expiresAt(),
                        challenge.resendAvailableAt(),
                        challenge.emailHint()));
    }

    /** Verifies a 6-digit email challenge code and issues a single-use step-up proof. */
    @PostMapping("/challenges/email/verify")
    @MutationAction("reauth.verify_email_challenge")
    public ResponseEntity<ReauthProofResponse> verifyEmailChallenge(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody VerifyEmailReauthChallengeRequest request,
            @RequestHeader(name = BFF_SECRET_HEADER, required = false) String bffSecret,
            @RequestHeader(name = BFF_CLIENT_IP_HEADER, required = false) String bffClientIp,
            HttpServletRequest servletRequest) {
        IssuedProof proof =
                reauthService.verifyEmailChallenge(
                        principal.id(),
                        principal.familyId(),
                        request.action(),
                        request.target(),
                        request.code(),
                        resolveClientIp(bffSecret, bffClientIp, servletRequest),
                        correlationId(servletRequest));
        return ResponseEntity.ok(toProofResponse(proof));
    }

    private ReauthProofResponse toProofResponse(IssuedProof proof) {
        return new ReauthProofResponse(
                proof.proofToken(), proof.expiresAt(), proof.action(), proof.target());
    }

    private String resolveClientIp(
            String bffSecret, String bffClientIp, HttpServletRequest servletRequest) {
        if (bffSecret != null
                && bffClientIp != null
                && !bffClientIp.isBlank()
                && MessageDigest.isEqual(
                        bffSharedSecret.getBytes(StandardCharsets.UTF_8),
                        bffSecret.getBytes(StandardCharsets.UTF_8))) {
            return bffClientIp.trim();
        }
        return servletRequest != null ? servletRequest.getRemoteAddr() : "unknown";
    }

    private String correlationId(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        Object value = request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID);
        return value != null ? value.toString() : null;
    }
}

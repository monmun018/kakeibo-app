package kakeibo.api.contract.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;
import kakeibo.platform.security.ReauthAction;

/** Request and response DTO contracts for step-up re-authentication endpoints. */
public class ReauthDtos {

    /** Password step-up verification payload bound to an action and target. */
    public record VerifyPasswordReauthRequest(
            @NotBlank String currentPassword,
            @NotNull ReauthAction action,
            @Size(max = 512) String target) {}

    /** Email one-time code issuance request payload for Google-only accounts. */
    public record SendEmailReauthChallengeRequest(
            @NotNull ReauthAction action, @Size(max = 512) String target) {}

    /** Email one-time code verification payload bound to an action and target. */
    public record VerifyEmailReauthChallengeRequest(
            @NotBlank @Size(max = 32) String code,
            @NotNull ReauthAction action,
            @Size(max = 512) String target) {}

    /** Issued single-use step-up proof returned to the BFF (never exposed to browser JS). */
    public record ReauthProofResponse(
            String proofToken, Instant expiresAt, ReauthAction action, String target) {}

    /** Metadata returned when issuing an email verification challenge. */
    public record EmailReauthChallengeResponse(
            UUID challengeId, Instant expiresAt, Instant resendAvailableAt, String emailHint) {}
}

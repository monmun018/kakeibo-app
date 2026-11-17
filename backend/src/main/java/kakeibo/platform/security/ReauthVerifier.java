package kakeibo.platform.security;

import java.util.UUID;

/** Application boundary enforcing single-use step-up re-authentication proofs bound to user, family, action, and target. */
public interface ReauthVerifier {

    /** Header carrying the server-held proof token forwarded by the BFF or direct API caller. */
    String REAUTH_PROOF_HEADER = "X-Reauth-Proof";

    /**
     * Validates and atomically consumes a single-use re-authentication proof, or throws {@link ReauthRequiredException}
     * (or {@link ReauthTokenFamilyRequiredException} for legacy family-less JWTs) before side effects occur.
     */
    void consumeProofOrRequireReauth(
            UUID userId,
            UUID familyId,
            String rawProofToken,
            ReauthAction action,
            String target,
            String correlationId);
}

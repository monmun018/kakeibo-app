package kakeibo.api.controller;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.auth.SessionDtos.RevokeAllSessionsResponse;
import kakeibo.api.contract.auth.SessionDtos.RevokeSessionResponse;
import kakeibo.api.contract.auth.SessionDtos.SessionListResponse;
import kakeibo.api.contract.auth.SessionDtos.UserSessionResponse;
import kakeibo.contexts.identity.auth.application.SessionManagementService;
import kakeibo.contexts.identity.auth.application.SessionManagementService.RevokeSessionResult;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.observability.RequestCorrelationFilter;
import kakeibo.platform.security.ReauthVerifier;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Authenticated REST boundary for listing and revoking the owner's active browser sessions. */
@RestController
@RequestMapping("/users/me/sessions")
public class UserSessionController {

    private final SessionManagementService sessionManagementService;

    /** Creates the session management controller. */
    public UserSessionController(SessionManagementService sessionManagementService) {
        this.sessionManagementService = sessionManagementService;
    }

    /** Lists all active device sessions belonging to the authenticated user. */
    @GetMapping
    public ResponseEntity<SessionListResponse> listSessions(
            @AuthenticationPrincipal UserPrincipal principal) {
        List<UserSessionResponse> sessions =
                sessionManagementService
                        .listActiveSessions(principal.id(), principal.familyId())
                        .stream()
                        .map(
                                item ->
                                        new UserSessionResponse(
                                                item.deviceId(),
                                                item.current(),
                                                item.trusted(),
                                                item.browserLabel(),
                                                item.createdAt(),
                                                item.lastActiveAt(),
                                                item.idleExpiresAt(),
                                                item.absoluteExpiresAt()))
                        .toList();
        return ResponseEntity.ok(new SessionListResponse(sessions));
    }

    /**
     * Revokes one device session belonging to the user. Revoking another device requires a fresh
     * step-up proof; revoking the current device succeeds immediately.
     */
    @PostMapping("/{deviceId}/revoke")
    @MutationAction("users.revoke_session")
    public ResponseEntity<RevokeSessionResponse> revokeSession(
            @AuthenticationPrincipal UserPrincipal principal,
            @PathVariable UUID deviceId,
            @RequestHeader(name = ReauthVerifier.REAUTH_PROOF_HEADER, required = false)
                    String reauthProof,
            HttpServletRequest servletRequest) {
        RevokeSessionResult result =
                sessionManagementService.revokeDeviceSession(
                        principal.id(),
                        principal.familyId(),
                        deviceId,
                        reauthProof,
                        correlationId(servletRequest));
        return ResponseEntity.ok(
                new RevokeSessionResponse(result.deviceId(), result.revokedCurrentSession()));
    }

    /** Revokes every active session belonging to the authenticated user after step-up verification. */
    @PostMapping("/revoke-all")
    @MutationAction("users.revoke_all_sessions")
    public ResponseEntity<RevokeAllSessionsResponse> revokeAllSessions(
            @AuthenticationPrincipal UserPrincipal principal,
            @RequestHeader(name = ReauthVerifier.REAUTH_PROOF_HEADER, required = false)
                    String reauthProof,
            HttpServletRequest servletRequest) {
        int revokedCount =
                sessionManagementService.revokeAllSessions(
                        principal.id(),
                        principal.familyId(),
                        reauthProof,
                        correlationId(servletRequest));
        return ResponseEntity.ok(new RevokeAllSessionsResponse(revokedCount));
    }

    private String correlationId(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        Object value = request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID);
        return value != null ? value.toString() : null;
    }
}

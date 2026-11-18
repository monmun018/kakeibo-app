package kakeibo.api.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import kakeibo.api.contract.users.UserDtos.ChangePasswordRequest;
import kakeibo.api.contract.users.UserDtos.UpdateProfileRequest;
import kakeibo.api.contract.users.UserDtos.UserProfileResponse;
import kakeibo.contexts.identity.profile.application.ProfileCommandService;
import kakeibo.contexts.identity.profile.application.ProfileCommandService.ChangePasswordCommand;
import kakeibo.contexts.identity.profile.application.ProfileCommandService.UpdateProfileCommand;
import kakeibo.contexts.identity.profile.application.ProfileQueryService;
import kakeibo.contexts.identity.profile.application.ProfileQueryService.MeQuery;
import kakeibo.contexts.identity.profile.application.UserProfileResult;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.observability.RequestCorrelationFilter;
import kakeibo.platform.security.ReauthVerifier;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Authenticated REST boundary for viewing and updating user profile and credentials. */
@RestController
@RequestMapping("/users")
public class UserController {

    private final ProfileCommandService profileCommandService;
    private final ProfileQueryService profileQueryService;

    /** Creates the user profile controller. */
    public UserController(
            ProfileCommandService profileCommandService, ProfileQueryService profileQueryService) {
        this.profileCommandService = profileCommandService;
        this.profileQueryService = profileQueryService;
    }

    @GetMapping("/me")
    public ResponseEntity<UserProfileResponse> me(@AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.ok(toResponse(profileQueryService.me(new MeQuery(principal.id()))));
    }

    @PatchMapping("/me")
    @MutationAction("users.update_profile")
    public ResponseEntity<UserProfileResponse> updateProfile(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody UpdateProfileRequest request) {
        UpdateProfileCommand command =
                new UpdateProfileCommand(principal.id(), request.name(), request.baseCurrency());
        UserProfileResult updatedProfile = profileCommandService.updateProfile(command);
        return ResponseEntity.ok(toResponse(updatedProfile));
    }

    @PostMapping("/me/password")
    @MutationAction("users.change_password")
    public ResponseEntity<Void> changePassword(
            @AuthenticationPrincipal UserPrincipal principal,
            @Valid @RequestBody ChangePasswordRequest request,
            @RequestHeader(name = ReauthVerifier.REAUTH_PROOF_HEADER, required = false)
                    String reauthProof,
            HttpServletRequest servletRequest) {
        profileCommandService.changePassword(
                new ChangePasswordCommand(
                        principal.id(),
                        principal.familyId(),
                        request.currentPassword(),
                        request.newPassword(),
                        reauthProof,
                        correlationId(servletRequest)));
        return ResponseEntity.noContent().build();
    }

    private String correlationId(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        Object value = request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID);
        return value != null ? value.toString() : null;
    }

    private UserProfileResponse toResponse(UserProfileResult result) {
        return new UserProfileResponse(
                result.id(),
                result.email(),
                result.name(),
                result.googleLinked(),
                result.hasPassword(),
                result.baseCurrency(),
                result.createdAt(),
                result.updatedAt());
    }
}

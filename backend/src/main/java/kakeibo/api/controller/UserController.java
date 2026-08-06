package kakeibo.api.controller;

import jakarta.validation.Valid;
import kakeibo.api.contract.users.UserDtos.ChangePasswordRequest;
import kakeibo.api.contract.users.UserDtos.UpdateProfileRequest;
import kakeibo.api.contract.users.UserDtos.UserProfileResponse;
import kakeibo.contexts.identity.application.UserProfileApplicationService;
import kakeibo.contexts.identity.application.UserProfileApplicationService.ChangePasswordCommand;
import kakeibo.contexts.identity.application.UserProfileApplicationService.MeQuery;
import kakeibo.contexts.identity.application.UserProfileApplicationService.UpdateProfileCommand;
import kakeibo.contexts.identity.application.UserProfileApplicationService.UserProfileResult;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/users")
public class UserController {

  private final UserProfileApplicationService userProfileApplicationService;

  public UserController(UserProfileApplicationService userProfileApplicationService) {
    this.userProfileApplicationService = userProfileApplicationService;
  }

  @GetMapping("/me")
  public ResponseEntity<UserProfileResponse> me(@AuthenticationPrincipal UserPrincipal principal) {
    return ResponseEntity.ok(
        toResponse(userProfileApplicationService.me(new MeQuery(principal.id()))));
  }

  @PatchMapping("/me")
  @MutationAction("users.update_profile")
  public ResponseEntity<UserProfileResponse> updateProfile(
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody UpdateProfileRequest request) {
    return ResponseEntity.ok(
        toResponse(
            userProfileApplicationService.updateProfile(
                new UpdateProfileCommand(principal.id(), request.name(), request.baseCurrency()))));
  }

  @PostMapping("/me/password")
  @MutationAction("users.change_password")
  public ResponseEntity<Void> changePassword(
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody ChangePasswordRequest request) {
    userProfileApplicationService.changePassword(
        new ChangePasswordCommand(
            principal.id(), request.currentPassword(), request.newPassword()));
    return ResponseEntity.noContent().build();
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

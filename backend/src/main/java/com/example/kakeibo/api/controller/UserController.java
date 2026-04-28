package com.example.kakeibo.api.controller;

import com.example.kakeibo.api.contract.users.UserDtos.ChangePasswordRequest;
import com.example.kakeibo.api.contract.users.UserDtos.UpdateProfileRequest;
import com.example.kakeibo.api.contract.users.UserDtos.UserProfileResponse;
import com.example.kakeibo.platform.security.UserPrincipal;
import com.example.kakeibo.contexts.identity.application.UserProfileApplicationService;
import com.example.kakeibo.contexts.identity.application.UserProfileApplicationService.ChangePasswordCommand;
import com.example.kakeibo.contexts.identity.application.UserProfileApplicationService.MeQuery;
import com.example.kakeibo.contexts.identity.application.UserProfileApplicationService.UpdateProfileCommand;
import com.example.kakeibo.contexts.identity.application.UserProfileApplicationService.UserProfileResult;
import com.example.kakeibo.platform.observability.MutationAction;
import jakarta.validation.Valid;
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
        return ResponseEntity.ok(toResponse(userProfileApplicationService.me(new MeQuery(principal.id()))));
    }

    @PatchMapping("/me")
    @MutationAction("users.update_profile")
    public ResponseEntity<UserProfileResponse> updateProfile(
            @AuthenticationPrincipal UserPrincipal principal, @Valid @RequestBody UpdateProfileRequest request) {
        return ResponseEntity.ok(toResponse(userProfileApplicationService.updateProfile(
                new UpdateProfileCommand(principal.id(), request.name(), request.baseCurrency()))));
    }

    @PostMapping("/me/password")
    @MutationAction("users.change_password")
    public ResponseEntity<Void> changePassword(
            @AuthenticationPrincipal UserPrincipal principal, @Valid @RequestBody ChangePasswordRequest request) {
        userProfileApplicationService.changePassword(new ChangePasswordCommand(
                principal.id(),
                request.currentPassword(),
                request.newPassword()));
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

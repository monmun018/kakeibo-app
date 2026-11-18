package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;
import kakeibo.api.contract.users.UserDtos.UpdateProfileRequest;
import kakeibo.api.contract.users.UserDtos.UserProfileResponse;
import kakeibo.contexts.identity.profile.application.ProfileCommandService;
import kakeibo.contexts.identity.profile.application.ProfileCommandService.UpdateProfileCommand;
import kakeibo.contexts.identity.profile.application.ProfileQueryService;
import kakeibo.contexts.identity.profile.application.UserProfileResult;
import kakeibo.platform.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** Unit tests verifying profile update contract and mapping on {@link UserController}. */
class UserControllerTest {

    private ProfileCommandService profileCommandService;
    private ProfileQueryService profileQueryService;
    private UserController controller;

    private final UUID userId = UUID.randomUUID();
    private final UserPrincipal principal =
            new UserPrincipal(userId, "user@example.com", "USER", UUID.randomUUID());

    @BeforeEach
    void setUp() {
        profileCommandService = mock(ProfileCommandService.class);
        profileQueryService = mock(ProfileQueryService.class);
        controller = new UserController(profileCommandService, profileQueryService);
    }

    @Test
    void updateProfileDispatchesCommandAndMapsUpdatedResponse() {
        OffsetDateTime createdAt = OffsetDateTime.of(2026, 10, 1, 9, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime updatedAt = OffsetDateTime.of(2026, 11, 18, 12, 30, 0, 0, ZoneOffset.UTC);
        UpdateProfileRequest request = new UpdateProfileRequest("Aoi Tanaka", "JPY");
        UpdateProfileCommand expectedCommand =
                new UpdateProfileCommand(userId, "Aoi Tanaka", "JPY");
        UserProfileResult result =
                new UserProfileResult(
                        userId,
                        "user@example.com",
                        "Aoi Tanaka",
                        true,
                        false,
                        "JPY",
                        createdAt,
                        updatedAt);
        when(profileCommandService.updateProfile(any())).thenReturn(result);

        ResponseEntity<UserProfileResponse> response = controller.updateProfile(principal, request);

        verify(profileCommandService).updateProfile(expectedCommand);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody())
                .isEqualTo(
                        new UserProfileResponse(
                                userId,
                                "user@example.com",
                                "Aoi Tanaka",
                                true,
                                false,
                                "JPY",
                                createdAt,
                                updatedAt));
    }
}

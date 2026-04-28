package com.example.kakeibo.api.contract.users;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.UUID;

public class UserDtos {

    public record UserProfileResponse(
            UUID id,
            String email,
            String name,
            boolean googleLinked,
            boolean hasPassword,
            String baseCurrency,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {}

    public record UpdateProfileRequest(
            @Size(max = 120) String name,
            @Size(min = 3, max = 8) String baseCurrency) {}

    public record ChangePasswordRequest(String currentPassword, @NotBlank @Size(min = 6) String newPassword) {}
}

package kakeibo.api.contract.imports;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.UUID;
import tools.jackson.databind.JsonNode;

public class BankImportRuleDtos {

    public record CreateRuleRequest(
            @NotBlank @Size(max = 100) String name,
            UUID sourceAccountId,
            Boolean enabled,
            Integer priority,
            @NotNull JsonNode condition,
            @NotBlank String actionKind,
            UUID suggestedCategoryId,
            UUID suggestedTargetAccountId,
            Short suggestedTargetProviderCode,
            @NotBlank String applicationMode) {}

    public record UpdateRuleRequest(
            @Size(max = 100) String name,
            UUID sourceAccountId,
            Boolean enabled,
            Integer priority,
            JsonNode condition,
            String actionKind,
            UUID suggestedCategoryId,
            UUID suggestedTargetAccountId,
            Short suggestedTargetProviderCode,
            String applicationMode) {}

    public record BankImportRuleResponse(
            UUID id,
            UUID userId,
            short providerCode,
            UUID sourceAccountId,
            String name,
            boolean enabled,
            int priority,
            JsonNode condition,
            String actionKind,
            UUID suggestedCategoryId,
            UUID suggestedTargetAccountId,
            Short suggestedTargetProviderCode,
            String applicationMode,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {}

    public record BankImportRuleTemplateResponse(
            String key,
            short providerCode,
            String name,
            String description,
            JsonNode condition,
            String actionKind,
            UUID suggestedCategoryId,
            UUID suggestedTargetAccountId,
            Short suggestedTargetProviderCode,
            String applicationMode,
            int priority) {}
}

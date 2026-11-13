package kakeibo.api.contract.categories;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Request and response DTO contracts for category management endpoints. */
public class CategoryDtos {

    /** Request payload for creating a category with required identity/type and optional parent, sort order, icon, and color. */
    public record CreateCategoryRequest(
            @NotBlank @Size(max = 100) String name,
            @NotNull CategoryTypeDto type,
            UUID parentId,
            Integer sortOrder,
            @Size(max = 64) String icon,
            @Size(max = 32) String color) {}

    public record UpdateCategoryRequest(
            @Size(max = 100) String name,
            CategoryTypeDto type,
            UUID parentId,
            Integer sortOrder,
            @Size(max = 64) String icon,
            @Size(max = 32) String color) {}

    public record CategoryResponse(
            UUID id,
            UUID userId,
            String name,
            CategoryTypeDto type,
            UUID parentId,
            Integer sortOrder,
            String icon,
            String color) {}
}

package kakeibo.api.contract.categories;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public class CategoryDtos {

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

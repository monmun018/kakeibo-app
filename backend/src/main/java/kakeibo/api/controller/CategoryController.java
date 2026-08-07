package kakeibo.api.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.categories.CategoryDtos.CategoryResponse;
import kakeibo.api.contract.categories.CategoryDtos.CreateCategoryRequest;
import kakeibo.api.contract.categories.CategoryDtos.UpdateCategoryRequest;
import kakeibo.contexts.ledger.category.application.CategoryApplicationService;
import kakeibo.contexts.ledger.category.application.CategoryApplicationService.CategoryResult;
import kakeibo.contexts.ledger.category.application.CategoryApplicationService.CreateCategoryCommand;
import kakeibo.contexts.ledger.category.application.CategoryApplicationService.DeleteCategoryCommand;
import kakeibo.contexts.ledger.category.application.CategoryApplicationService.ListCategoriesQuery;
import kakeibo.contexts.ledger.category.application.CategoryApplicationService.UpdateCategoryCommand;
import kakeibo.platform.observability.MutationAction;
import kakeibo.platform.security.UserPrincipal;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/categories")
public class CategoryController {

  private final CategoryApplicationService categoryApplicationService;

  public CategoryController(CategoryApplicationService categoryApplicationService) {
    this.categoryApplicationService = categoryApplicationService;
  }

  @PostMapping
  @MutationAction("categories.create")
  public ResponseEntity<CategoryResponse> create(
      @AuthenticationPrincipal UserPrincipal principal,
      @Valid @RequestBody CreateCategoryRequest request) {
    return ResponseEntity.ok(
        toResponse(
            categoryApplicationService.create(
                new CreateCategoryCommand(
                    principal.id(),
                    request.name(),
                    request.type(),
                    request.parentId(),
                    request.sortOrder(),
                    request.icon(),
                    request.color()))));
  }

  @GetMapping
  public ResponseEntity<List<CategoryResponse>> list(
      @AuthenticationPrincipal UserPrincipal principal) {
    return ResponseEntity.ok(
        categoryApplicationService.listByUser(new ListCategoriesQuery(principal.id())).stream()
            .map(this::toResponse)
            .toList());
  }

  @PatchMapping("/{id}")
  @MutationAction("categories.update")
  public ResponseEntity<CategoryResponse> update(
      @AuthenticationPrincipal UserPrincipal principal,
      @PathVariable("id") UUID id,
      @Valid @RequestBody UpdateCategoryRequest request) {
    return ResponseEntity.ok(
        toResponse(
            categoryApplicationService.update(
                new UpdateCategoryCommand(
                    principal.id(),
                    id,
                    request.name(),
                    request.type(),
                    request.parentId(),
                    request.sortOrder(),
                    request.icon(),
                    request.color()))));
  }

  @PostMapping("/{id}/delete")
  @MutationAction("categories.delete")
  public ResponseEntity<Void> delete(
      @AuthenticationPrincipal UserPrincipal principal, @PathVariable("id") UUID id) {
    categoryApplicationService.delete(new DeleteCategoryCommand(principal.id(), id));
    return ResponseEntity.noContent().build();
  }

  private CategoryResponse toResponse(CategoryResult result) {
    return new CategoryResponse(
        result.id(),
        result.userId(),
        result.name(),
        result.type(),
        result.parentId(),
        result.sortOrder(),
        result.icon(),
        result.color());
  }
}

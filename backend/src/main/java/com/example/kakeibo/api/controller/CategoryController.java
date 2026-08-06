package com.example.kakeibo.api.controller;

import com.example.kakeibo.api.contract.categories.CategoryDtos.CategoryResponse;
import com.example.kakeibo.api.contract.categories.CategoryDtos.CreateCategoryRequest;
import com.example.kakeibo.api.contract.categories.CategoryDtos.UpdateCategoryRequest;
import com.example.kakeibo.contexts.categories.application.CategoryApplicationService;
import com.example.kakeibo.contexts.categories.application.CategoryApplicationService.CategoryResult;
import com.example.kakeibo.contexts.categories.application.CategoryApplicationService.CreateCategoryCommand;
import com.example.kakeibo.contexts.categories.application.CategoryApplicationService.DeleteCategoryCommand;
import com.example.kakeibo.contexts.categories.application.CategoryApplicationService.ListCategoriesQuery;
import com.example.kakeibo.contexts.categories.application.CategoryApplicationService.UpdateCategoryCommand;
import com.example.kakeibo.platform.observability.MutationAction;
import com.example.kakeibo.platform.security.UserPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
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

import { bffRequest } from "../../lib/bff-request";
import type {
  Category,
  CategoryCreateInput,
  CategoryOption,
  CategoryUpdateInput,
} from "./model";

type CategoryDto = {
  id: string;
  name: string;
  type: Category["type"];
  parentId?: string | null;
  sortOrder?: number;
  icon?: string;
  color?: string;
  userId?: string;
};

function mapCategoryDto(dto: CategoryDto): Category {
  return {
    id: dto.id,
    name: dto.name,
    type: dto.type,
    parentId: dto.parentId ?? undefined,
    sortOrder: dto.sortOrder,
    icon: dto.icon,
    color: dto.color,
  };
}

export async function listCategories(): Promise<Category[]> {
  const dtos = await bffRequest<CategoryDto[]>("/categories");
  return dtos.map(mapCategoryDto);
}

export async function listCategoryOptions(): Promise<CategoryOption[]> {
  const categories = await listCategories();
  return categories.map((cat) => ({
    id: cat.id,
    name: cat.name,
    type: cat.type,
    icon: cat.icon,
    color: cat.color,
  }));
}

export async function createCategory(input: CategoryCreateInput): Promise<Category> {
  const dto = await bffRequest<CategoryDto>("/categories", {
    method: "POST",
    json: input,
  });
  return mapCategoryDto(dto);
}

export async function updateCategory(
  id: string,
  input: CategoryUpdateInput,
): Promise<Category> {
  const dto = await bffRequest<CategoryDto>(`/categories/${encodeURIComponent(id)}`, {
    method: "PATCH",
    json: input,
  });
  return mapCategoryDto(dto);
}

export async function deleteCategory(id: string): Promise<void> {
  await bffRequest<void>(`/categories/${encodeURIComponent(id)}/delete`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
  });
}


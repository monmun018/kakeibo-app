export type CategoryType = "income" | "expense";

export type Category = {
  id: string;
  name: string;
  type: CategoryType;
  parentId?: string;
  sortOrder?: number;
  icon?: string;
  color?: string;
};

export type CategoryOption = Pick<Category, "id" | "name" | "type" | "icon" | "color">;

export type CategoryCreateInput = {
  name: string;
  type: CategoryType;
  parentId?: string | null;
  icon: string;
  color: string;
};

export type CategoryUpdateInput = Partial<CategoryCreateInput> & { sortOrder?: number };

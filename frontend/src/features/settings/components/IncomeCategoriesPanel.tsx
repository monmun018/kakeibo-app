"use client";

import { Pencil, Trash2 } from "lucide-react";
import { type FormEvent, useMemo, useState } from "react";
import { Button } from "../../../components/ui/button";
import { useI18n } from "../../../components/i18n-provider";
import { useNotification } from "../../../components/notification-provider";
import { EmptyState } from "../../../components/ui/empty-state";
import { TextField } from "../../../components/ui/field";
import { extractErrorMessage } from "../../../lib/api-error";
import { getCategoryIcon } from "../../../lib/category-icons";
import {
  useCategories,
  useCreateCategoryMutation,
  useDeleteCategoryMutation,
  useUpdateCategoryMutation,
  type Category,
} from "../../categories";
import { SettingsGroup, SettingsPaneHeader } from "./SettingsLayout";

export function IncomeCategoriesPanel() {
  const { t } = useI18n();
  const notification = useNotification();
  const { data: allCategories = [], isLoading } = useCategories();
  const createCategoryMutation = useCreateCategoryMutation();
  const updateCategoryMutation = useUpdateCategoryMutation();
  const deleteCategoryMutation = useDeleteCategoryMutation();

  const [editingCat, setEditingCat] = useState<Category | null>(null);
  const [catName, setCatName] = useState("");
  const [catIcon, setCatIcon] = useState("dots");

  const incomeCategories = useMemo(
    () => allCategories.filter((cat) => cat.type === "income"),
    [allCategories],
  );

  const handleSave = async (event: FormEvent) => {
    event.preventDefault();
    if (!catName.trim()) return;
    try {
      if (editingCat) {
        await updateCategoryMutation.mutateAsync({
          id: editingCat.id,
          data: {
            name: catName.trim(),
            type: "income",
            icon: catIcon,
          },
        });
        notification.success(t("categoriesPage.status.updated"));
      } else {
        await createCategoryMutation.mutateAsync({
          name: catName.trim(),
          type: "income",
          icon: catIcon,
          color: "#10b981",
        });
        notification.success(t("categoriesPage.status.created"));
      }
      setEditingCat(null);
      setCatName("");
      setCatIcon("dots");
    } catch (err: unknown) {
      notification.error(extractErrorMessage(err, t) || t("categoriesPage.errors.save"));
    }
  };

  const handleDelete = async (cat: Category) => {
    if (!confirm(t("categoriesPage.confirmDelete").replace("%s", cat.name))) return;
    try {
      await deleteCategoryMutation.mutateAsync(cat.id);
      notification.success(t("categoriesPage.status.deleted"));
      if (editingCat?.id === cat.id) {
        setEditingCat(null);
        setCatName("");
      }
    } catch (err: unknown) {
      notification.error(extractErrorMessage(err, t) || t("categoriesPage.errors.delete"));
    }
  };

  return (
    <div>
      <SettingsPaneHeader
        title={t("settingsPage.nav.categories")}
        description={t("settingsPage.descriptions.categories")}
      />

      <SettingsGroup>
        <form onSubmit={handleSave} className="flex flex-col gap-2 sm:flex-row sm:items-end">
          <TextField
            value={catName}
            onChange={(event) => setCatName(event.target.value)}
            placeholder={t("categoriesPage.form.namePlaceholder")}
            aria-label={t("categoriesPage.form.namePlaceholder")}
            wrapperClassName="flex-1"
            controlClassName="h-10 py-2 rounded-[10px]"
            required
          />
          <div className="flex items-center gap-2">
            {editingCat ? (
              <Button
                type="button"
                variant="secondary"
                size="sm"
                onClick={() => {
                  setEditingCat(null);
                  setCatName("");
                  setCatIcon("dots");
                }}
              >
                {t("common.cancel")}
              </Button>
            ) : null}
            <Button
              type="submit"
              variant="primary"
              size="sm"
              loading={createCategoryMutation.isPending || updateCategoryMutation.isPending}
            >
              {editingCat ? t("common.save") : t("common.add")}
            </Button>
          </div>
        </form>

        {isLoading ? (
          <p className="py-4 text-sm text-[var(--color-text-muted)]" role="status">
            {t("common.loading")}
          </p>
        ) : incomeCategories.length === 0 ? (
          <EmptyState
            variant="compact"
            title={t("settingsPage.categoriesEmpty")}
            className="rounded-[12px] border border-dashed border-[var(--color-border-default)] bg-[var(--color-surface-muted)]/60"
          />
        ) : (
          <ul className="divide-y divide-[var(--color-border-subtle)] border-y border-[var(--color-border-subtle)]">
            {incomeCategories.map((cat) => {
              const Icon = getCategoryIcon(cat.icon || "dots");
              return (
                <li key={cat.id} className="flex items-center justify-between gap-3 py-2.5">
                  <div className="flex min-w-0 items-center gap-2.5">
                    <span className="inline-flex h-7 w-7 shrink-0 items-center justify-center rounded-[8px] bg-[var(--color-surface-muted)] text-[var(--color-primary-700)]">
                      <Icon className="h-4 w-4" aria-hidden="true" />
                    </span>
                    <span className="truncate text-sm font-medium text-[var(--color-text-strong)]">
                      {cat.name}
                    </span>
                  </div>
                  <div className="flex shrink-0 items-center gap-1">
                    <button
                      type="button"
                      aria-label={`${t("common.edit")} ${cat.name}`}
                      onClick={() => {
                        setEditingCat(cat);
                        setCatName(cat.name);
                        setCatIcon(cat.icon || "dots");
                      }}
                      className="rounded-[6px] p-1.5 text-[var(--color-text-muted)] transition hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)]"
                    >
                      <Pencil className="h-3.5 w-3.5" aria-hidden="true" />
                    </button>
                    <button
                      type="button"
                      aria-label={`${t("common.delete")} ${cat.name}`}
                      onClick={() => void handleDelete(cat)}
                      className="rounded-[6px] p-1.5 text-[var(--color-error-700)] transition hover:bg-[var(--color-error-50)]"
                    >
                      <Trash2 className="h-3.5 w-3.5" aria-hidden="true" />
                    </button>
                  </div>
                </li>
              );
            })}
          </ul>
        )}
      </SettingsGroup>
    </div>
  );
}

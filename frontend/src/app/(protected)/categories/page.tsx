"use client";

import { Dialog, Transition } from "@headlessui/react";
import { Fragment, FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { Banknote, GripVertical, Plus, Receipt } from "lucide-react";
import { Button } from "../../../components/button";
import { useI18n } from "../../../components/i18n-provider";
import { useNotification } from "../../../components/notification-provider";
import { ProtectedShell } from "../../../components/protected-shell";
import { Skeleton } from "../../../components/skeleton";
import { useIsPhone } from "../../../hooks/use-is-phone";
import { getAccessToken } from "../../../lib/auth-client";
import { getCategoryIcon, ICON_OPTIONS } from "../../../lib/category-icons";
import { EmptyState, LoadingState } from "../../../components/ui/empty-state";
import { extractErrorMessage, localizedFetch } from "../../../lib/api-error";

type CategoryType = "income" | "expense";
type Category = {
  id: string;
  name: string;
  type: CategoryType;
  parentId?: string;
  sortOrder?: number;
  icon?: string;
  color?: string;
  createdAt?: string;
};
type ApiListResponse<T> = { items?: T[] };

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const API_BASE_URL = sanitizeBaseUrl(DEFAULT_API_BASE_URL);

function sanitizeBaseUrl(url: string) {
  return url.trim().replace(/\/+$/, "");
}

export default function CategoriesPage() {
  const { t } = useI18n();
  const [categories, setCategories] = useState<Category[]>([]);
  const [activeType, setActiveType] = useState<CategoryType>("expense");
  const [loading, setLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [showModal, setShowModal] = useState(false);
  const [showIconPicker, setShowIconPicker] = useState(false);
  const [editing, setEditing] = useState<Category | null>(null);
  const [sortMode, setSortMode] = useState(false);
  const [savingOrder, setSavingOrder] = useState(false);
  const [draggingCategoryId, setDraggingCategoryId] = useState<string | null>(null);
  const [dragOverCategoryId, setDragOverCategoryId] = useState<string | null>(null);
  const [form, setForm] = useState<{
    name: string;
    type: CategoryType;
    parentId: string;
    icon: string;
    color: string;
  }>({
    name: "",
    type: "expense",
    parentId: "",
    icon: "dots",
    color: "#9ca3af",
  });

  const token = useMemo(() => (getAccessToken()), []);
  const isPhone = useIsPhone();
  const notification = useNotification();

  const request = useCallback(
    async <T,>(path: string, options?: RequestInit): Promise<T> => {
      const endpoint = API_BASE_URL;
      const res = await localizedFetch(t, `${endpoint}${path}`, {
        ...options,
        headers: {
          "Content-Type": "application/json",
          ...(options?.headers || {}),
          ...(token ? { Authorization: `Bearer ${token}` } : {}),
        },
      });
      const text = await res.text();
      let payload: any = null;
      try {
        payload = text ? JSON.parse(text) : null;
      } catch {
        payload = text;
      }
      if (!res.ok) {
        throw new Error(extractErrorMessage(payload, t));
      }
      return payload;
    },
    [t, token],
  );

  const loadCategories = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const res = await request<ApiListResponse<Category> | Category[]>("/categories");
      const items = Array.isArray(res) ? res : res.items || [];
      setCategories(items);
    } catch (err: any) {
      setError(err?.message || t("categoriesPage.errors.load"));
    } finally {
      setLoading(false);
    }
  }, [request, t]);

  useEffect(() => {
    loadCategories();
  }, [loadCategories]);

  const openCreate = () => {
    setEditing(null);
    setForm({ name: "", type: activeType, parentId: "", icon: "dots", color: "#9ca3af" });
    setError(null);
    setShowIconPicker(false);
    setShowModal(true);
  };

  const openEdit = (category: Category) => {
    setEditing(category);
    setForm({
      name: category.name || "",
      type: category.type || "expense",
      parentId: category.parentId || "",
      icon: category.icon || "dots",
      color: category.color || "#9ca3af",
    });
    setError(null);
    setShowIconPicker(false);
    setShowModal(true);
  };

  const closeModal = () => {
    setShowModal(false);
    setEditing(null);
    setShowIconPicker(false);
  };

  const handleSubmit = async (e: FormEvent) => {
    e.preventDefault();
    setSubmitting(true);
    setError(null);
    try {
      const body = {
        name: form.name.trim(),
        type: form.type,
        parentId: form.parentId || null,
        icon: form.icon.trim() || "dots",
        color: form.color.trim() || "#9ca3af",
      };
      if (!body.name) {
        setError(t("categoriesPage.errors.nameRequired"));
        setSubmitting(false);
        return;
      }
      if (editing) {
        await request(`/categories/${editing.id}`, { method: "PATCH", body: JSON.stringify(body) });
      } else {
        await request("/categories", { method: "POST", body: JSON.stringify(body) });
      }
      await loadCategories();
      closeModal();
      notification.success(editing ? t("categoriesPage.status.updated") : t("categoriesPage.status.created"));
    } catch (err: any) {
      setError(err?.message || t("categoriesPage.errors.save"));
    } finally {
      setSubmitting(false);
    }
  };

  const handleDelete = async (category: Category) => {
    if (!confirm(t("categoriesPage.confirmDelete").replace("%s", category.name))) return;
    setError(null);
    try {
      await request(`/categories/${category.id}/delete`, { method: "POST" });
      await loadCategories();
      notification.success(t("categoriesPage.status.deleted"));
    } catch (err: any) {
      setError(err?.message || t("categoriesPage.errors.delete"));
    }
  };

  const toSortOrder = useCallback((category: Category) => {
    return typeof category.sortOrder === "number" ? category.sortOrder : Number.MAX_SAFE_INTEGER;
  }, []);

  const visibleCategories = useMemo(
    () =>
      categories
        .filter((category) => category.type === activeType)
        .sort((a, b) => toSortOrder(a) - toSortOrder(b) || a.name.localeCompare(b.name)),
    [activeType, categories, toSortOrder],
  );

  const reorderCategories = useCallback(
    (sourceId: string, targetId: string) => {
      if (!sourceId || !targetId || sourceId === targetId) return;
      setCategories((prev) => {
        const ordered = prev
          .filter((category) => category.type === activeType)
          .sort((a, b) => toSortOrder(a) - toSortOrder(b) || a.name.localeCompare(b.name));

        const sourceIndex = ordered.findIndex((category) => category.id === sourceId);
        const targetIndex = ordered.findIndex((category) => category.id === targetId);
        if (sourceIndex < 0 || targetIndex < 0) return prev;

        const moved = [...ordered];
        const [picked] = moved.splice(sourceIndex, 1);
        moved.splice(targetIndex, 0, picked);

        const sortOrderMap = new Map(moved.map((category, index) => [category.id, index]));
        return prev.map((category) =>
          category.type === activeType
            ? {
                ...category,
                sortOrder: sortOrderMap.get(category.id) ?? category.sortOrder,
              }
            : category,
        );
      });
    },
    [activeType, toSortOrder],
  );

  const handleSaveOrder = useCallback(async () => {
    setSavingOrder(true);
    setError(null);
    try {
      const ordered = categories
        .filter((category) => category.type === activeType)
        .sort((a, b) => toSortOrder(a) - toSortOrder(b) || a.name.localeCompare(b.name));
      const updates = ordered
        .map((category, index) => ({
          id: category.id,
          sortOrder: index,
          changed: category.sortOrder !== index,
        }))
        .filter((item) => item.changed);

      await Promise.all(
        updates.map((item) =>
          request(`/categories/${item.id}`, {
            method: "PATCH",
            body: JSON.stringify({ sortOrder: item.sortOrder }),
          }),
        ),
      );
      setSortMode(false);
      setDraggingCategoryId(null);
      setDragOverCategoryId(null);
      await loadCategories();
      notification.success(t("categoriesPage.status.orderUpdated"));
    } catch (err: any) {
      setError(err?.message || t("categoriesPage.errors.saveOrder"));
    } finally {
      setSavingOrder(false);
    }
  }, [activeType, categories, loadCategories, request, toSortOrder]);

  const handleCancelSortMode = useCallback(async () => {
    setSortMode(false);
    setDraggingCategoryId(null);
    setDragOverCategoryId(null);
    await loadCategories();
  }, [loadCategories]);

  return (
    <ProtectedShell title={t("categoriesPage.title")} hideContentHeader>
      <div className="mx-auto w-full max-w-6xl">
        <div className="border-b border-[var(--color-border-subtle)] px-1 py-4 md:px-2">
          <div className="flex flex-col gap-3 md:flex-row md:items-center md:justify-between">
            <h1 className="text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)] md:text-[20px]">
              {t("categoriesPage.title")}
            </h1>
            <div className="flex flex-wrap gap-2 self-start md:self-auto">
              {!sortMode ? (
                <>
                  <button
                    type="button"
                    onClick={() => {
                      setError(null);
                      setSortMode(true);
                    }}
                    disabled={loading || submitting}
                    className="inline-flex h-10 items-center rounded-[12px] border border-[var(--color-border-default)] bg-white px-3.5 text-[14px] font-semibold text-[var(--color-text-base)] transition hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)] disabled:cursor-not-allowed disabled:opacity-60"
                  >
                    {t("categoriesPage.saveOrder")}
                  </button>
                  <button
                    type="button"
                    onClick={openCreate}
                    className="inline-flex h-10 items-center gap-2 rounded-[12px] bg-[linear-gradient(135deg,var(--color-primary-800)_0%,var(--color-primary-500)_100%)] px-4 text-[14px] font-semibold text-white shadow-[var(--shadow-button-primary)] transition hover:brightness-[0.98]"
                  >
                    <Plus className="h-4 w-4" />
                    {t("categoriesPage.modal.newTitle")}
                  </button>
                </>
              ) : (
                <>
                  <Button
                    type="button"
                    variant="secondary"
                    onClick={() => void handleCancelSortMode()}
                    disabled={savingOrder}
                  >
                    {t("common.cancel")}
                  </Button>
                  <Button
                    type="button"
                    variant="primary"
                    onClick={() => void handleSaveOrder()}
                    loading={savingOrder}
                    loadingLabel={t("categoriesPage.modal.saving")}
                    disabled={savingOrder}
                  >
                    {t("common.save")}
                  </Button>
                </>
              )}
            </div>
          </div>
          <div className="mt-3 flex flex-wrap items-center gap-2">
            {(["expense", "income"] as CategoryType[]).map((type) => {
              const active = activeType === type;
              return (
                <button
                  key={type}
                  type="button"
                  onClick={() => setActiveType(type)}
                  disabled={sortMode || savingOrder}
                  className={`inline-flex items-center gap-1.5 rounded-full border px-3.5 py-1.5 text-[13px] font-semibold transition disabled:cursor-not-allowed disabled:opacity-60 ${
                    active
                      ? "border-[var(--color-primary-300)] bg-[var(--color-primary-50)] text-[var(--color-primary-900)]"
                      : "border-[var(--color-border-default)] bg-white text-[var(--color-text-base)] hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-muted)]"
                  }`}
                >
                  {type === "expense" ? <Receipt className="h-4 w-4" /> : <Banknote className="h-4 w-4" />}
                  <span>{type === "expense" ? t("calendar.type.expense") : t("calendar.type.income")}</span>
                </button>
              );
            })}
          </div>
        </div>
      </div>

      {error ? (
        <div className="mx-auto mt-4 w-full max-w-6xl rounded-[16px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-[14px] text-[var(--color-error-800)]">
          {error}
        </div>
      ) : null}

      <div className="mx-auto mt-4 w-full max-w-6xl overflow-hidden rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] shadow-[var(--shadow-soft)]">
        {sortMode ? (
          <div className="space-y-2 px-4 py-4 md:px-6">
            <p className="text-[13px] text-[var(--color-text-muted)]">
              Drag and drop categories to change display order for{" "}
              <span className="font-semibold capitalize text-[var(--color-text-strong)]">
                {activeType === "expense" ? t("calendar.type.expense") : t("calendar.type.income")}
              </span>
              .
            </p>

            {loading && visibleCategories.length === 0 && (
              <>
                {Array.from({ length: 3 }).map((_, idx) => (
                  <div key={idx} className="rounded-[12px] border border-[var(--color-border-subtle)] bg-white p-3">
                    <Skeleton className="h-6 w-full" />
                  </div>
                ))}
              </>
            )}

            {!loading && visibleCategories.length === 0 ? (
              <EmptyState
                title={`No ${activeType === "expense" ? t("calendar.type.expense") : t("calendar.type.income")} categories to sort.`}
                description={t("categoriesPage.description")}
              />
            ) : null}

            {!loading &&
              visibleCategories.map((category, index) => {
                const isDragging = draggingCategoryId === category.id;
                const isDragOver = dragOverCategoryId === category.id && draggingCategoryId !== category.id;
                return (
                  <div
                    key={category.id}
                    draggable
                    onDragStart={(event) => {
                      setDraggingCategoryId(category.id);
                      event.dataTransfer.setData("text/category-id", category.id);
                      event.dataTransfer.effectAllowed = "move";
                    }}
                    onDragOver={(event) => {
                      event.preventDefault();
                      event.dataTransfer.dropEffect = "move";
                      if (dragOverCategoryId !== category.id) setDragOverCategoryId(category.id);
                    }}
                    onDragLeave={() => {
                      if (dragOverCategoryId === category.id) setDragOverCategoryId(null);
                    }}
                    onDrop={(event) => {
                      event.preventDefault();
                      const sourceId = event.dataTransfer.getData("text/category-id") || draggingCategoryId || "";
                      reorderCategories(sourceId, category.id);
                      setDragOverCategoryId(null);
                      setDraggingCategoryId(null);
                    }}
                    onDragEnd={() => {
                      setDragOverCategoryId(null);
                      setDraggingCategoryId(null);
                    }}
                    className={`rounded-[12px] border bg-white px-3 py-2 transition ${
                      isDragging
                        ? "border-[var(--color-primary-300)] opacity-60"
                        : isDragOver
                          ? "border-[var(--color-primary-400)] ring-2 ring-[var(--color-primary-100)]"
                          : "border-[var(--color-border-subtle)]"
                    }`}
                  >
                    <div className="flex items-center gap-3">
                      <span className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] text-[var(--color-text-muted)]">
                        <GripVertical className="h-4 w-4" />
                      </span>
                      <span className="w-6 text-center text-[11px] font-semibold text-[var(--color-text-muted)]">
                        {index + 1}
                      </span>
                      <span
                        className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] border border-[var(--color-border-subtle)]"
                        style={{
                          backgroundColor: category.color ? `${category.color}1A` : "var(--color-surface-muted)",
                        }}
                      >
                        {(() => {
                          const Icon = getCategoryIcon(category.icon || "dots");
                          return (
                            <Icon className="h-4 w-4" style={{ color: category.color || "var(--color-text-muted)" }} />
                          );
                        })()}
                      </span>
                      <div className="min-w-0">
                        <p className="truncate text-[14px] font-semibold text-[var(--color-text-strong)]">
                          {category.name}
                        </p>
                        <p className="truncate text-[12px] text-[var(--color-text-muted)]">
                          {category.parentId
                            ? categories.find((c) => c.id === category.parentId)?.name || category.parentId
                            : t("categoriesPage.noParent")}
                        </p>
                      </div>
                    </div>
                  </div>
                );
              })}
          </div>
        ) : (
          <>
            {!isPhone && (
              <div className="overflow-x-auto">
                <table className="min-w-full text-[14px]">
                  <caption className="sr-only">{t("categoriesPage.title")}</caption>
                  <thead className="bg-[var(--color-surface-muted)]">
                    <tr>
                      <th
                        scope="col"
                        className="px-4 py-3 text-left text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)] md:px-6"
                      >
                        {t("accountsPage.table.name")}
                      </th>
                      <th
                        scope="col"
                        className="px-4 py-3 text-left text-[11px] font-semibold uppercase tracking-[0.08em] text-[var(--color-text-muted)]"
                      >
                        {t("categoriesPage.parentLabel")}
                      </th>
                      <th scope="col" className="px-4 py-3 md:px-6">
                        <span className="sr-only">{t("transactions.buttons.edit")}</span>
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    {loading && visibleCategories.length === 0 && (
                      <>
                        {Array.from({ length: 3 }).map((_, idx) => (
                          <tr key={idx} className="border-t border-[var(--color-border-subtle)]">
                            <td className="px-4 py-3 md:px-6">
                              <Skeleton className="h-4 w-40" />
                            </td>
                            <td className="px-4 py-3">
                              <Skeleton className="h-4 w-32" />
                            </td>
                            <td className="px-4 py-3 md:px-6">
                              <Skeleton className="ml-auto h-8 w-24" />
                            </td>
                          </tr>
                        ))}
                      </>
                    )}

                    {!loading && visibleCategories.length === 0 ? (
                      <tr>
                        <td colSpan={3} className="px-4 py-6 md:px-6">
                          <EmptyState
                            title={`No ${activeType === "expense" ? t("calendar.type.expense") : t("calendar.type.income")} categories yet.`}
                            description={t("categoriesPage.description")}
                          />
                        </td>
                      </tr>
                    ) : null}

                    {visibleCategories.map((category, idx) => (
                      <tr
                        key={category.id}
                        className={`transition hover:bg-[var(--color-surface-muted)] ${
                          idx > 0 || !loading ? "border-t border-[var(--color-border-subtle)]" : ""
                        }`}
                      >
                        <td className="px-4 py-3 md:px-6">
                          <span className="inline-flex items-center gap-2">
                            <span
                              className="inline-flex h-8 w-8 items-center justify-center rounded-[10px] border border-[var(--color-border-subtle)]"
                              style={{
                                backgroundColor: category.color ? `${category.color}1A` : "var(--color-surface-muted)",
                              }}
                            >
                              {(() => {
                                const Icon = getCategoryIcon(category.icon || "dots");
                                return (
                                  <Icon
                                    className="h-4 w-4"
                                    style={{ color: category.color || "var(--color-text-muted)" }}
                                  />
                                );
                              })()}
                            </span>
                            <span className="text-[14px] font-semibold text-[var(--color-text-strong)]">
                              {category.name}
                            </span>
                          </span>
                        </td>
                        <td className="px-4 py-3 text-[14px] text-[var(--color-text-base)]">
                          {category.parentId
                            ? categories.find((c) => c.id === category.parentId)?.name || category.parentId
                            : "—"}
                        </td>
                        <td className="px-4 py-3 text-right md:px-6">
                          <div className="flex justify-end gap-2">
                            <Button type="button" variant="secondary" size="sm" onClick={() => openEdit(category)}>
                              {t("transactions.buttons.edit")}
                            </Button>
                            <Button type="button" variant="danger" size="sm" onClick={() => handleDelete(category)}>
                              {t("transactions.buttons.delete")}
                            </Button>
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}

            {isPhone && (
              <div className="divide-y divide-[var(--color-border-subtle)]">
                {loading && visibleCategories.length === 0 && (
                  <>
                    {Array.from({ length: 3 }).map((_, idx) => (
                      <div key={idx} className="px-4 py-4">
                        <Skeleton className="h-5 w-36" />
                        <Skeleton className="mt-3 h-4 w-32" />
                      </div>
                    ))}
                  </>
                )}

                {!loading && visibleCategories.length === 0 ? (
                  <div className="px-4 py-6">
                    <EmptyState
                      title={`No ${activeType === "expense" ? t("calendar.type.expense") : t("calendar.type.income")} categories yet.`}
                      description={t("categoriesPage.description")}
                    />
                  </div>
                ) : null}

                {visibleCategories.map((category) => (
                  <div key={category.id} className="px-4 py-4">
                    <div className="flex items-start gap-3">
                      <span
                        className="inline-flex h-10 w-10 items-center justify-center rounded-[12px] border border-[var(--color-border-subtle)]"
                        style={{
                          backgroundColor: category.color ? `${category.color}1A` : "var(--color-surface-muted)",
                        }}
                      >
                        {(() => {
                          const Icon = getCategoryIcon(category.icon || "dots");
                          return (
                            <Icon className="h-5 w-5" style={{ color: category.color || "var(--color-text-muted)" }} />
                          );
                        })()}
                      </span>
                      <div>
                        <p className="text-[15px] font-bold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
                          {category.name}
                        </p>
                        <p className="mt-0.5 text-[13px] text-[var(--color-text-muted)]">
                          {category.parentId
                            ? categories.find((c) => c.id === category.parentId)?.name || category.parentId
                            : t("categoriesPage.noParent")}
                        </p>
                      </div>
                    </div>

                    <div className="mt-3 flex flex-wrap gap-2">
                      <Button
                        type="button"
                        variant="secondary"
                        size="md"
                        className="flex-1"
                        onClick={() => openEdit(category)}
                      >
                        {t("transactions.buttons.edit")}
                      </Button>
                      <Button
                        type="button"
                        variant="danger"
                        size="md"
                        className="flex-1"
                        onClick={() => handleDelete(category)}
                      >
                        {t("transactions.buttons.delete")}
                      </Button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </>
        )}
      </div>

      <Transition show={showModal} as={Fragment}>
        <Dialog onClose={closeModal} className="relative z-50">
          <Transition.Child
            as={Fragment}
            enter="transition-opacity ease-out duration-200"
            enterFrom="opacity-0"
            enterTo="opacity-100"
            leave="transition-opacity ease-in duration-150"
            leaveFrom="opacity-100"
            leaveTo="opacity-0"
          >
            <div
              className="fixed inset-0 bg-[color-mix(in_oklab,var(--color-neutral-900)_40%,transparent)]"
              aria-hidden="true"
            />
          </Transition.Child>

          <div className="fixed inset-0 overflow-y-auto">
            <div className="flex min-h-full items-center justify-center p-4">
              <Transition.Child
                as={Fragment}
                enter="transition ease-out duration-200 transform"
                enterFrom="opacity-0 scale-95"
                enterTo="opacity-100 scale-100"
                leave="transition ease-in duration-150 transform"
                leaveFrom="opacity-100 scale-100"
                leaveTo="opacity-0 scale-95"
              >
                <Dialog.Panel className="w-full max-w-lg rounded-[18px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-6 shadow-xl">
                  <Dialog.Title className="text-[18px] font-extrabold tracking-[var(--tracking-medium)] text-[var(--color-text-strong)]">
                    {editing ? t("categoriesPage.modal.editTitle") : t("categoriesPage.modal.newTitle")}
                  </Dialog.Title>
                  <Dialog.Description className="mt-1 text-[13px] text-[var(--color-text-muted)]">
                    {editing ? t("categoriesPage.modal.editDescription") : t("categoriesPage.modal.newDescription")}
                  </Dialog.Description>

                  <form className="mt-4 space-y-4" onSubmit={handleSubmit}>
                    <label className="block space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("accountsPage.table.name")}
                      </span>
                      <input
                        value={form.name}
                        onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))}
                        required
                        className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      />
                    </label>

                    <label className="block space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("accountsPage.table.type")}
                      </span>
                      <select
                        value={form.type}
                        onChange={(e) => setForm((f) => ({ ...f, type: e.target.value as CategoryType }))}
                        className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      >
                        <option value="expense">{t("calendar.type.expense")}</option>
                        <option value="income">{t("calendar.type.income")}</option>
                      </select>
                    </label>

                    <label className="block space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("categoriesPage.parentOptional")}
                      </span>
                      <select
                        value={form.parentId}
                        onChange={(e) => setForm((f) => ({ ...f, parentId: e.target.value }))}
                        className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      >
                        <option value="">{t("categoriesPage.noParent")}</option>
                        {categories
                          .filter((c) => c.type === form.type && (!editing || c.id !== editing.id))
                          .map((c) => (
                            <option key={c.id} value={c.id}>
                              {c.name}
                            </option>
                          ))}
                      </select>
                    </label>

                    <div className="relative space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("categoriesPage.iconLabel")}
                      </span>
                      <button
                        type="button"
                        onClick={() => setShowIconPicker((open) => !open)}
                        className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                      >
                        <span className="inline-flex items-center gap-2">
                          {(() => {
                            const Icon = getCategoryIcon(form.icon);
                            return (
                              <Icon className="h-4 w-4" style={{ color: form.color || "var(--color-text-muted)" }} />
                            );
                          })()}
                          <span>{form.icon}</span>
                        </span>
                      </button>
                      {showIconPicker && (
                        <div className="absolute z-20 mt-1 grid w-full grid-cols-5 gap-1 rounded-[12px] border border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] p-2 shadow-[var(--shadow-raised)]">
                          {ICON_OPTIONS.map((icon) => (
                            <button
                              key={icon}
                              type="button"
                              onClick={() => {
                                setForm((f) => ({ ...f, icon }));
                                setShowIconPicker(false);
                              }}
                              className={`inline-flex h-10 items-center justify-center rounded-[10px] border transition ${
                                form.icon === icon
                                  ? "border-[var(--color-primary-300)] bg-[var(--color-primary-50)] text-[var(--color-primary-700)]"
                                  : "border-[var(--color-border-subtle)] bg-white text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)]"
                              }`}
                              title={icon}
                            >
                              {(() => {
                                const Icon = getCategoryIcon(icon);
                                return (
                                  <Icon
                                    className="h-4 w-4"
                                    style={{
                                      color:
                                        form.icon === icon
                                          ? form.color || "var(--color-primary-700)"
                                          : "var(--color-text-base)",
                                    }}
                                  />
                                );
                              })()}
                            </button>
                          ))}
                        </div>
                      )}
                    </div>

                    <label className="block space-y-2">
                      <span className="text-[12px] font-semibold text-[var(--color-text-muted)]">
                        {t("categoriesPage.colorLabel")}
                      </span>
                      <div className="flex items-center gap-2">
                        <input
                          type="color"
                          value={form.color}
                          onChange={(e) => setForm((f) => ({ ...f, color: e.target.value }))}
                          className="h-10 w-12 cursor-pointer rounded-[10px] border border-[var(--color-border-default)] bg-white p-1"
                        />
                        <input
                          value={form.color}
                          onChange={(e) => setForm((f) => ({ ...f, color: e.target.value }))}
                          className="w-full rounded-[12px] border border-[var(--color-border-default)] bg-white px-3 py-2 text-[14px] text-[var(--color-text-strong)] outline-none transition focus:border-[var(--color-primary-400)] focus:ring-4 focus:ring-[var(--focus-ring)]"
                        />
                      </div>
                    </label>

                    {error && (
                      <div className="rounded-[12px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-3 py-2 text-[13px] text-[var(--color-error-800)]">
                        {error}
                      </div>
                    )}

                    <div className="flex justify-end gap-3">
                      <Button type="button" variant="secondary" onClick={closeModal}>
                        {t("common.cancel")}
                      </Button>
                      <Button
                        type="submit"
                        variant="primary"
                        loading={submitting}
                        loadingLabel={editing ? t("categoriesPage.modal.saving") : t("categoriesPage.modal.creating")}
                        disabled={submitting}
                      >
                        {editing ? t("categoriesPage.modal.saveChanges") : t("categoriesPage.modal.createCategory")}
                      </Button>
                    </div>
                  </form>
                </Dialog.Panel>
              </Transition.Child>
            </div>
          </div>
        </Dialog>
      </Transition>
    </ProtectedShell>
  );
}

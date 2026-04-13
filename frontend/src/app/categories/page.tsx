"use client";

import { Dialog, Transition } from "@headlessui/react";
import { Fragment, FormEvent, useCallback, useEffect, useMemo, useState } from "react";
import { Banknote, GripVertical, Receipt } from "lucide-react";
import { Button } from "../../components/button";
import { useI18n } from "../../components/i18n-provider";
import { useNotification } from "../../components/notification-provider";
import { ProtectedShell } from "../../components/protected-shell";
import { Skeleton } from "../../components/skeleton";
import { useIsPhone } from "../../hooks/use-is-phone";
import { getCategoryIcon, ICON_OPTIONS } from "../../lib/category-icons";
import { EmptyState, LoadingState } from "../../components/ui/empty-state";
import { Surface } from "../../components/ui/surface";
import { isUiDemoMode } from "../../lib/ui-demo-mode";
import { demoCategories } from "../../lib/ui-demo-data";

type CategoryType = "income" | "expense";
type Category = { id: string; name: string; type: CategoryType; parentId?: string; sortOrder?: number; icon?: string; color?: string; createdAt?: string };
type ApiListResponse<T> = { items?: T[] };
type ApiError = { error?: { code?: string; message?: string }; code?: string; message?: string };

const DEFAULT_API_BASE_URL = process.env.NEXT_PUBLIC_API_BASE_URL ?? "/api";
const API_BASE_URL = sanitizeBaseUrl(DEFAULT_API_BASE_URL);

function sanitizeBaseUrl(url: string) {
  return url.trim().replace(/\/+$/, "");
}

function extractErrorMessage(payload: unknown): string {
  if (!payload) return "Request failed. The server did not return a response.";
  if (typeof payload === "string") return payload;
  if (typeof payload === "object") {
    const err = payload as ApiError;
    if (err.error) return [err.error.code, err.error.message].filter(Boolean).join(" — ") || "Request failed.";
    return [err.code, err.message].filter(Boolean).join(" — ") || "Request failed.";
  }
  return "Request failed. Check API base URL and token.";
}

export default function CategoriesPage() {
  const { t } = useI18n();
  if (isUiDemoMode()) {
    return (
      <ProtectedShell title={t("categoriesPage.title")} description={t("categoriesPage.description")}>
        <Surface padding="md">
          <div className="flex items-start justify-between gap-4">
            <div>
              <p className="eyebrow-label">{t("shell.workspace")}</p>
              <h2 className="headline-sm mt-2 text-[var(--color-text-strong)]">{t("categoriesPage.title")}</h2>
              <p className="body-md mt-2 text-[var(--color-text-muted)]">
                Demo mode: category CRUD is disabled. This view focuses on the list layout and grouping.
              </p>
            </div>
            <Button type="button" variant="primary" disabled>
              {t("categoriesPage.modal.newTitle")}
            </Button>
          </div>

          <div className="mt-4 grid gap-2 md:grid-cols-2">
            {demoCategories.map((cat) => (
              <div
                key={cat.id}
                className="flex items-center justify-between gap-3 rounded-[16px] border border-[var(--color-border-default)] bg-white px-4 py-3 shadow-[var(--shadow-soft)]"
              >
                <div className="min-w-0">
                  <p className="title-sm truncate text-[var(--color-text-strong)]">{cat.name}</p>
                  <p className="body-sm text-[var(--color-text-muted)]">{cat.type === "expense" ? t("calendar.type.expense") : t("calendar.type.income")}</p>
                </div>
                <span
                  className={`label-md rounded-full px-3 py-1 ${
                    cat.type === "expense"
                      ? "bg-[var(--color-error-50)] text-[var(--color-error-800)]"
                      : "bg-[var(--color-success-50)] text-[var(--color-success-800)]"
                  }`}
                >
                  {cat.type.toUpperCase()}
                </span>
              </div>
            ))}
          </div>
        </Surface>
      </ProtectedShell>
    );
  }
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
  const [form, setForm] = useState<{ name: string; type: CategoryType; parentId: string; icon: string; color: string }>({
    name: "",
    type: "expense",
    parentId: "",
    icon: "dots",
    color: "#9ca3af",
  });

  const token = useMemo(() => (typeof window !== "undefined" ? localStorage.getItem("accessToken") || "" : ""), []);
  const isPhone = useIsPhone();
  const notification = useNotification();

  const request = useCallback(async <T,>(path: string, options?: RequestInit): Promise<T> => {
    const endpoint = API_BASE_URL;
    const res = await fetch(`${endpoint}${path}`, {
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
      throw new Error(extractErrorMessage(payload));
    }
    return payload;
  }, [token]);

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
        .map((category, index) => ({ id: category.id, sortOrder: index, changed: category.sortOrder !== index }))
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
    <ProtectedShell
      title={t("categoriesPage.title")}
      description={t("categoriesPage.description")}
    >
      {error ? (
        <div className="rounded-[16px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-4 py-3 text-sm text-[var(--color-error-800)]">
          {error}
        </div>
      ) : null}

      <Surface padding="none" className="overflow-hidden">
        <div className="flex flex-col gap-3 border-b border-[var(--color-border-subtle)] bg-[var(--color-surface-default)] px-4 py-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex flex-wrap items-center gap-2">
            <span className="title-sm text-[var(--color-text-strong)]">{t("categoriesPage.title")}</span>
            <div className="inline-flex rounded-[14px] border border-[var(--color-border-default)] bg-[var(--color-surface-muted)] p-1">
              {(["expense", "income"] as CategoryType[]).map((type) => (
                (() => {
                  const active = activeType === type;
                  const tone =
                    type === "expense"
                      ? active
                        ? "bg-[var(--color-error-50)] text-[var(--color-error-800)] shadow-[var(--shadow-soft)]"
                        : "text-[var(--color-error-800)]/90 hover:bg-[var(--color-error-50)]"
                      : active
                        ? "bg-[var(--color-success-50)] text-[var(--color-success-800)] shadow-[var(--shadow-soft)]"
                        : "text-[var(--color-success-800)] hover:bg-[var(--color-success-50)]";
                  return (
                <button
                  key={type}
                  type="button"
                  onClick={() => setActiveType(type)}
                  disabled={sortMode || savingOrder}
                  className={`label-lg rounded-[12px] px-3 py-2 transition-[background-color,transform,filter] duration-200 ease-out focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] active:translate-y-px active:scale-[0.985] active:duration-100 ${tone}`}
                >
                  <span className="inline-flex items-center gap-1.5">
                    {type === "expense" ? <Receipt className="h-4 w-4" /> : <Banknote className="h-4 w-4" />}
                    <span>{type === "expense" ? t("calendar.type.expense") : t("calendar.type.income")}</span>
                  </span>
                </button>
                  );
                })()
              ))}
            </div>
          </div>
          <div className="flex flex-wrap gap-2">
            {!sortMode ? (
              <>
                <Button
                  type="button"
                  variant="secondary"
                  onClick={() => {
                    setError(null);
                    setSortMode(true);
                  }}
                  disabled={loading || submitting}
                >
                  Save order
                </Button>
                <Button type="button" variant="primary" onClick={openCreate}>
                  {t("categoriesPage.modal.newTitle")}
                </Button>
              </>
            ) : (
              <>
                <Button type="button" variant="secondary" onClick={() => void handleCancelSortMode()} disabled={savingOrder}>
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
        {sortMode ? (
          <div className="space-y-3 px-4 py-4">
            <p className="body-md text-[var(--color-text-muted)]">
              Drag and drop categories to change display order for <span className="font-semibold capitalize">{activeType === "expense" ? t("calendar.type.expense") : t("calendar.type.income")}</span>.
            </p>

            {loading && visibleCategories.length === 0 && (
              <>
                {Array.from({ length: 3 }).map((_, idx) => (
                  <div key={idx} className="rounded-lg border border-slate-200 bg-white p-3 shadow-sm">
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
                    className={`rounded-xl border bg-white px-3 py-2 shadow-sm transition ${
                      isDragging
                        ? "border-blue-300 opacity-60"
                        : isDragOver
                          ? "border-blue-400 ring-2 ring-blue-100"
                          : "border-slate-200"
                    }`}
                  >
                    <div className="flex items-center gap-3">
                      <span className="inline-flex h-8 w-8 items-center justify-center rounded-lg border border-slate-200 bg-slate-50 text-slate-500">
                        <GripVertical className="h-4 w-4" />
                      </span>
                      <span className="w-6 text-center text-xs font-semibold text-slate-500">{index + 1}</span>
                      <span
                        className="inline-flex h-7 w-7 items-center justify-center rounded-md border border-slate-200"
                        style={{ backgroundColor: category.color ? `${category.color}1A` : "#f8fafc" }}
                      >
                        {(() => {
                          const Icon = getCategoryIcon(category.icon || "dots");
                          return <Icon className="h-4 w-4" style={{ color: category.color || "#64748b" }} />;
                        })()}
                      </span>
                      <div className="min-w-0">
                        <p className="truncate text-sm font-semibold text-slate-900">{category.name}</p>
                        <p className="truncate text-xs text-slate-500">
                          {category.parentId ? categories.find((c) => c.id === category.parentId)?.name || category.parentId : t("categoriesPage.noParent")}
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
                <table className="min-w-full divide-y divide-slate-200 text-sm">
                  <thead className="bg-slate-50">
                    <tr>
                      <th className="px-4 py-3 text-left font-semibold uppercase tracking-wide text-slate-500">{t("accountsPage.table.name")}</th>
                      <th className="px-4 py-3 text-left font-semibold uppercase tracking-wide text-slate-500">Parent</th>
                      <th className="px-4 py-3"></th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-slate-200">
                    {loading && visibleCategories.length === 0 && (
                      <>
                        {Array.from({ length: 3 }).map((_, idx) => (
                          <tr key={idx}>
                            <td className="px-4 py-3">
                              <Skeleton className="h-4 w-40" />
                            </td>
                            <td className="px-4 py-3">
                              <Skeleton className="h-4 w-32" />
                            </td>
                            <td className="px-4 py-3">
                              <Skeleton className="ml-auto h-8 w-24" />
                            </td>
                          </tr>
                        ))}
                      </>
                    )}

                    {!loading && visibleCategories.length === 0 ? (
                      <tr>
                        <td colSpan={3} className="px-4 py-6">
                          <EmptyState
                            title={`No ${activeType === "expense" ? t("calendar.type.expense") : t("calendar.type.income")} categories yet.`}
                            description={t("categoriesPage.description")}
                          />
                        </td>
                      </tr>
                    ) : null}

                    {visibleCategories.map((category) => (
                      <tr key={category.id} className="hover:bg-slate-50/60">
                        <td className="px-4 py-3 text-slate-900">
                          <span className="inline-flex items-center gap-2">
                            <span
                              className="inline-flex h-7 w-7 items-center justify-center rounded-md border border-slate-200"
                              style={{ backgroundColor: category.color ? `${category.color}1A` : "#f8fafc" }}
                            >
                              {(() => {
                                const Icon = getCategoryIcon(category.icon || "dots");
                                return <Icon className="h-4 w-4" style={{ color: category.color || "#64748b" }} />;
                              })()}
                            </span>
                            <span className="font-medium">{category.name}</span>
                          </span>
                        </td>
                        <td className="px-4 py-3 text-slate-700">
                          {category.parentId ? categories.find((c) => c.id === category.parentId)?.name || category.parentId : "—"}
                        </td>
                        <td className="px-4 py-3 text-right">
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
              <div className="grid gap-3 px-4 py-4">
                {loading && visibleCategories.length === 0 && (
                  <>
                    {Array.from({ length: 3 }).map((_, idx) => (
                      <div key={idx} className="rounded-lg border border-slate-200 bg-white p-4 shadow-sm">
                        <Skeleton className="h-5 w-36" />
                        <div className="mt-3 flex items-center justify-between gap-3">
                          <Skeleton className="h-6 w-16" />
                          <Skeleton className="h-5 w-24" />
                        </div>
                        <Skeleton className="mt-3 h-4 w-32" />
                      </div>
                    ))}
                  </>
                )}

                {!loading && visibleCategories.length === 0 ? (
                  <EmptyState
                    title={`No ${activeType === "expense" ? t("calendar.type.expense") : t("calendar.type.income")} categories yet.`}
                    description={t("categoriesPage.description")}
                  />
                ) : null}

                {visibleCategories.map((category) => (
                  <div key={category.id} className="rounded-lg border border-slate-200 bg-white p-4 shadow-sm">
                    <div className="flex items-start gap-3">
                      <span
                        className="inline-flex h-8 w-8 items-center justify-center rounded-md border border-slate-200"
                        style={{ backgroundColor: category.color ? `${category.color}1A` : "#f8fafc" }}
                      >
                        {(() => {
                          const Icon = getCategoryIcon(category.icon || "dots");
                          return <Icon className="h-4 w-4" style={{ color: category.color || "#64748b" }} />;
                        })()}
                      </span>
                      <div>
                        <p className="text-base font-semibold text-slate-900">{category.name}</p>
                        <p className="text-sm text-slate-600">
                          {category.parentId ? categories.find((c) => c.id === category.parentId)?.name || category.parentId : t("categoriesPage.noParent")}
                        </p>
                      </div>
                    </div>

                    <div className="mt-3 flex flex-wrap gap-2">
                      <Button type="button" variant="secondary" size="md" className="flex-1" onClick={() => openEdit(category)}>
                        {t("transactions.buttons.edit")}
                      </Button>
                      <Button type="button" variant="danger" size="md" className="flex-1" onClick={() => handleDelete(category)}>
                        {t("transactions.buttons.delete")}
                      </Button>
                    </div>
                  </div>
                ))}
              </div>
            )}
          </>
        )}
      </Surface>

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
            <div className="fixed inset-0 bg-slate-900/40" aria-hidden="true" />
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
                <Dialog.Panel className="w-full max-w-lg rounded-2xl border border-slate-200 bg-white p-6 shadow-xl">
                  <Dialog.Title className="text-xl font-bold text-slate-900">{editing ? t("categoriesPage.modal.editTitle") : t("categoriesPage.modal.newTitle")}</Dialog.Title>
                  <Dialog.Description className="text-sm text-slate-600">
                    {editing ? t("categoriesPage.modal.editDescription") : t("categoriesPage.modal.newDescription")}
                  </Dialog.Description>

                  <form className="mt-4 space-y-4" onSubmit={handleSubmit}>
                    <label className="block space-y-2">
                      <span className="text-sm font-semibold text-slate-700">{t("accountsPage.table.name")}</span>
                      <input
                        value={form.name}
                        onChange={(e) => setForm((f) => ({ ...f, name: e.target.value }))}
                        required
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      />
                    </label>

                    <label className="block space-y-2">
                      <span className="text-sm font-semibold text-slate-700">{t("accountsPage.table.type")}</span>
                      <select
                        value={form.type}
                        onChange={(e) => setForm((f) => ({ ...f, type: e.target.value as CategoryType }))}
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      >
                        <option value="expense">{t("calendar.type.expense")}</option>
                        <option value="income">{t("calendar.type.income")}</option>
                      </select>
                    </label>

                    <label className="block space-y-2">
                      <span className="text-sm font-semibold text-slate-700">Parent (optional)</span>
                      <select
                        value={form.parentId}
                        onChange={(e) => setForm((f) => ({ ...f, parentId: e.target.value }))}
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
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
                      <span className="text-sm font-semibold text-slate-700">Icon</span>
                      <button
                        type="button"
                        onClick={() => setShowIconPicker((open) => !open)}
                        className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                      >
                        <span className="inline-flex items-center gap-2">
                          {(() => {
                            const Icon = getCategoryIcon(form.icon);
                            return <Icon className="h-4 w-4" style={{ color: form.color || "#64748b" }} />;
                          })()}
                          <span>{form.icon}</span>
                        </span>
                      </button>
                      {showIconPicker && (
                        <div className="absolute z-20 mt-1 grid w-full grid-cols-5 gap-1 rounded-lg border border-slate-200 bg-white p-2 shadow-lg">
                          {ICON_OPTIONS.map((icon) => (
                            <button
                              key={icon}
                              type="button"
                              onClick={() => {
                                setForm((f) => ({ ...f, icon }));
                                setShowIconPicker(false);
                              }}
                              className={`inline-flex h-10 items-center justify-center rounded-md border text-base transition ${
                                form.icon === icon
                                  ? "border-blue-300 bg-blue-50 text-blue-700"
                                  : "border-slate-200 bg-white text-slate-700 hover:bg-slate-50"
                              }`}
                              title={icon}
                            >
                              {(() => {
                                const Icon = getCategoryIcon(icon);
                                return <Icon className="h-4 w-4" style={{ color: form.icon === icon ? form.color || "#1d4ed8" : "#475569" }} />;
                              })()}
                            </button>
                          ))}
                        </div>
                      )}
                    </div>

                    <label className="block space-y-2">
                      <span className="text-sm font-semibold text-slate-700">Color</span>
                      <div className="flex items-center gap-2">
                        <input
                          type="color"
                          value={form.color}
                          onChange={(e) => setForm((f) => ({ ...f, color: e.target.value }))}
                          className="h-10 w-12 cursor-pointer rounded border border-slate-200 bg-white p-1"
                        />
                        <input
                          value={form.color}
                          onChange={(e) => setForm((f) => ({ ...f, color: e.target.value }))}
                          className="w-full rounded-lg border border-slate-200 px-3 py-2 text-slate-900 shadow-sm outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-100"
                        />
                      </div>
                    </label>

                    {error && <div className="rounded-lg border border-rose-200 bg-rose-50 px-3 py-2 text-sm text-rose-700">{error}</div>}

                    <div className="flex justify-end gap-3">
                      <Button type="button" variant="secondary" onClick={closeModal}>
                        Cancel
                      </Button>
                      <Button
                        type="submit"
                        variant="primary"
                        loading={submitting}
                        loadingLabel={editing ? "Saving…" : "Creating…"}
                        disabled={submitting}
                      >
                        {editing ? "Save changes" : "Create category"}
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

"use client";

import type { Dispatch, FormEvent, ReactNode, SetStateAction } from "react";
import { Button } from "../../../components/button";
import { TransactionFormFields, type TransactionFormErrors, type TransactionFormModel } from "./TransactionFormFields";
import type { AccountOption } from "../../accounts";
import type { CategoryOption } from "../../categories";
import { useI18n } from "../../../components/i18n-provider";

type Props = {
  form: TransactionFormModel;
  setForm: Dispatch<SetStateAction<TransactionFormModel>>;
  accounts: AccountOption[];
  categories: CategoryOption[];
  onSubmit: (event: FormEvent<HTMLFormElement>) => void | Promise<void>;
  onCancel: () => void;
  submitting?: boolean;
  errors?: TransactionFormErrors;
  errorMessage?: ReactNode;
  submitLabel?: ReactNode;
  submittingLabel?: ReactNode;
  showManageCategories?: boolean;
  /** Keeps a transaction's legacy category selectable while it is being edited. */
  preserveCategoryId?: string;
  className?: string;
};

/**
 * Shared transaction mutation form used by create and edit flows.
 * Owns only the form layout and actions; callers retain validation and mutation orchestration.
 */
export function TransactionEditorForm({
  form,
  setForm,
  accounts,
  categories,
  onSubmit,
  onCancel,
  submitting = false,
  errors,
  errorMessage,
  submitLabel,
  submittingLabel,
  showManageCategories = false,
  preserveCategoryId,
  className,
}: Props) {
  const { t } = useI18n();

  return (
    <form data-testid="transaction-editor-form" onSubmit={onSubmit} className={className ?? "space-y-4"}>
      {errorMessage ? (
        <div
          role="alert"
          className="rounded-[12px] border border-[var(--color-error-200)] bg-[var(--color-error-50)] px-3 py-2.5 text-sm text-[var(--color-error-700)]"
        >
          {errorMessage}
        </div>
      ) : null}

      <TransactionFormFields
        form={form}
        setForm={setForm}
        accounts={accounts}
        categories={categories}
        errors={errors}
        showManageCategories={showManageCategories}
        preserveCategoryId={preserveCategoryId}
        variant="entry"
      />

      <div className="flex items-center justify-end gap-2 pt-2">
        <Button type="button" variant="secondary" onClick={onCancel} disabled={submitting}>
          {t("common.cancel")}
        </Button>
        <Button
          type="submit"
          loading={submitting}
          loadingLabel={submittingLabel ?? t("common.saving")}
          disabled={submitting}
        >
          {submitLabel ?? t("common.save")}
        </Button>
      </div>
    </form>
  );
}

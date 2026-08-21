import React from "react";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { Button } from "../components/button";
import { NotificationProvider, useNotification } from "../components/notification-provider";
import { Skeleton } from "../components/skeleton";
import { SelectField, TextField, TextareaField } from "../components/ui/field";
import { I18nProvider } from "../components/i18n-provider";
import { PageHeader } from "../components/ui/page-header";
import { EmptyState, ErrorState, LoadingState } from "../components/ui/empty-state";
import { TransactionRow } from "../components/ui/transaction-row";
import { BudgetProgress } from "../components/ui/budget-progress";

function NotificationHarness({ onAction }: { onAction: () => Promise<void> | void }) {
  const notification = useNotification();

  return (
    <button
      type="button"
      onClick={() =>
        notification.notify({
          tone: "success",
          message: "Saved successfully",
          actionLabel: "Undo",
          onAction,
          durationMs: 0,
        })
      }
    >
      Trigger notification
    </button>
  );
}

describe("ui foundation primitives", () => {
  it("renders button loading and success states without changing API", () => {
    const { rerender } = render(
      <Button loading loadingLabel="Saving">
        Save
      </Button>,
    );

    const loadingButton = screen.getByRole("button", { name: "Saving" });
    expect(loadingButton).toBeDisabled();
    expect(loadingButton).toHaveAttribute("aria-busy", "true");

    rerender(
      <Button success successLabel="Saved">
        Save
      </Button>,
    );

    expect(screen.getByRole("button", { name: "Saved" })).toBeEnabled();
  });

  it("renders field primitives with helper and error semantics", () => {
    render(
      <div>
        <TextField
          label="Amount"
          helperText="Use the account currency"
          error="Amount is required"
          defaultValue=""
        />
        <SelectField label="Currency" defaultValue="JPY">
          <option value="JPY">JPY</option>
        </SelectField>
        <TextareaField label="Note" defaultValue="Lunch" disabled />
      </div>,
    );

    const amount = screen.getByLabelText("Amount");
    expect(amount).toHaveAttribute("aria-invalid", "true");
    expect(screen.getByText("Use the account currency")).toBeInTheDocument();
    expect(screen.getByText("Amount is required")).toBeInTheDocument();
    expect(screen.getByLabelText("Currency")).toHaveValue("JPY");
    expect(screen.getByLabelText("Note")).toBeDisabled();
  });

  it("renders and handles notification actions through the provider contract", async () => {
    const user = userEvent.setup();
    const onAction = vi.fn();

    render(
      <I18nProvider>
        <NotificationProvider>
          <NotificationHarness onAction={onAction} />
        </NotificationProvider>
      </I18nProvider>,
    );

    await user.click(screen.getByRole("button", { name: "Trigger notification" }));

    await waitFor(() => expect(screen.getByText("Saved successfully")).toBeInTheDocument());
    expect(screen.getByRole("button", { name: /close toast/i })).toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: "Undo" }));

    await waitFor(() => expect(onAction).toHaveBeenCalledTimes(1));
  });

  it("keeps skeleton API minimal while using the new neutral surface treatment", () => {
    const { container } = render(<Skeleton className="h-6 w-24" />);
    expect(container.firstChild).toHaveClass("animate-pulse");
    expect(container.firstChild).toHaveClass("bg-[var(--color-surface-muted)]");
    expect(container.firstChild).toHaveClass("h-6");
  });

  it("lays out a plain page header with actions and controls", () => {
    const { container } = render(
      <PageHeader
        variant="plain"
        eyebrow="Overview"
        title="Transactions"
        description="Review recent activity"
        actions={<button type="button">Add</button>}
        controls={
          <label>
            Search <input />
          </label>
        }
      />,
    );

    expect(screen.getByRole("heading", { name: "Transactions" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Add" })).toBeInTheDocument();
    expect(screen.getByLabelText("Search")).toBeInTheDocument();
    expect(container.firstChild).toHaveAttribute("data-variant", "plain");
    expect(container.firstChild).toHaveClass("border-b");
  });

  it("activates transaction rows by keyboard without swallowing nested actions", async () => {
    const user = userEvent.setup();
    const onActivate = vi.fn();
    const onDelete = vi.fn();
    render(
      <TransactionRow
        tone="expense"
        leading={<span>Icon</span>}
        title="Food"
        subtitle="Wallet · Lunch"
        amount="-1,200"
        amountMeta="JPY"
        onActivate={onActivate}
        actions={
          <button type="button" onClick={onDelete}>
            Delete
          </button>
        }
      />,
    );

    const row = screen.getByRole("button", { name: /Food/ });
    row.focus();
    await user.keyboard("{Enter}");
    expect(onActivate).toHaveBeenCalledTimes(1);
    await user.click(screen.getByRole("button", { name: "Delete" }));
    expect(onDelete).toHaveBeenCalledTimes(1);
    expect(onActivate).toHaveBeenCalledTimes(1);
  });

  it("forwards draggable transaction row events", () => {
    const onDragStart = vi.fn();
    render(
      <TransactionRow tone="transfer" title="Transfer" amount="500" draggable onDragStart={onDragStart} />,
    );
    const row = screen.getByText("Transfer").closest("article");
    expect(row).toHaveAttribute("draggable", "true");
    row?.dispatchEvent(new Event("dragstart", { bubbles: true }));
    expect(onDragStart).toHaveBeenCalledTimes(1);
  });

  it("provides canonical compact async states with accessible loading semantics", () => {
    render(
      <div>
        <LoadingState variant="compact" label="Loading ledger" />
        <EmptyState variant="compact" title="No transactions" />
        <ErrorState variant="compact" title="Could not load" />
      </div>,
    );
    expect(screen.getByRole("status")).toHaveTextContent("Loading ledger");
    expect(screen.getByText("No transactions").parentElement).toHaveAttribute("data-variant", "compact");
    expect(screen.getByText("Could not load").parentElement).toHaveAttribute("data-variant", "compact");
  });

  it("renders precomputed budget progress without owning thresholds", () => {
    render(
      <BudgetProgress
        percentage={135}
        status="warning"
        label="Food"
        statusLabel="Needs review"
        meta="13,500 / 10,000"
      />,
    );
    expect(screen.getByRole("progressbar", { name: "Food" })).toHaveAttribute("aria-valuenow", "135");
    expect(screen.getByTestId("budget-progress-fill")).toHaveStyle({ width: "100%" });
    expect(screen.getByText("Needs review")).toHaveAttribute("data-status", "warning");
    expect(screen.getByText("13,500 / 10,000")).toBeInTheDocument();
  });
});

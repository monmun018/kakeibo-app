import { readFileSync } from "node:fs";
import { resolve } from "node:path";
import React from "react";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { Button } from "../components/ui/button";
import { NotificationProvider, useNotification } from "../components/notification-provider";
import { Skeleton } from "../components/ui/skeleton";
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

  it.each([TextField, TextareaField])("preserves external validation and hints on text controls", (Field) => {
    render(
      <>
        <span id="label">Note</span>
        <span id="notice">Check spelling</span>
        <Field aria-labelledby="label" aria-invalid="true" aria-describedby="notice" helperText="Required" />
      </>,
    );
    const field = screen.getByRole("textbox", { name: "Note" });
    expect(field).toHaveAttribute("aria-invalid", "true");
    expect(field).toHaveAccessibleDescription("Check spelling Required");
  });

  it("preserves external select labels, validation and descriptions alongside local hints", () => {
    const { rerender } = render(
      <>
        <span id="account-label">Source account</span>
        <span id="notice">Select an active account</span>
        <SelectField
          aria-labelledby="account-label"
          aria-invalid="true"
          aria-describedby="notice"
          helperText="Required"
        />
      </>,
    );
    const field = screen.getByRole("combobox", { name: "Source account" });
    expect(field).toHaveAttribute("aria-invalid", "true");
    expect(field).toHaveAccessibleDescription("Select an active account Required");
    rerender(
      <>
        <span id="notice">No accounts</span>
        <SelectField label="Account" aria-invalid="false" aria-describedby="notice" error="Cannot save" />
      </>,
    );
    expect(screen.getByRole("combobox")).toHaveAttribute("aria-invalid", "true");
    expect(screen.getByRole("combobox")).toHaveAccessibleDescription("No accounts Cannot save");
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

  it("preserves accessible name when label is a ReactNode with explicit accessibleLabel", () => {
    render(
      <BudgetProgress
        percentage={80}
        status="healthy"
        accessibleLabel="Groceries"
        label={<span>Icon Groceries</span>}
      />,
    );
    expect(screen.getByRole("progressbar", { name: "Groceries" })).toHaveAttribute("aria-valuenow", "80");
  });

  it("applies solid token background and inverse text without linear-gradient on primary button variant", () => {
    render(<Button variant="primary">Primary Action</Button>);
    const button = screen.getByRole("button", { name: "Primary Action" });
    expect(button.className).not.toContain("linear-gradient");
    expect(button.className).toContain("bg-[var(--color-primary-800)]");
    expect(button.className).toContain("text-[var(--color-text-inverse)]");
  });

  it("ensures protected-app UI and shared styles do not contain linear-gradient", () => {
    const protectedFiles = [
      "src/app/globals.css",
      "src/app/(protected)/tools/page.tsx",
      "src/components/app-shell.tsx",
      "src/components/mobile-bottom-navigation.tsx",
      "src/components/ui/button.tsx",
      "src/components/ui/month-navigator.tsx",
      "src/features/accounts/AccountsScreen.tsx",
      "src/features/analytics/components/DashboardClient.tsx",
      "src/features/budgets/BudgetsScreen.tsx",
      "src/features/calendar/CalendarScreen.tsx",
      "src/features/calendar/components/CalendarDayCell.tsx",
      "src/features/calendar/components/DayDetailPanel.tsx",
      "src/features/profile/ProfileScreen.tsx",
      "src/features/settings/SettingsScreen.tsx",
      "src/features/transactions/TransactionsScreen.tsx",
      "src/features/transactions/components/TransactionsFilter.tsx",
    ];

    for (const relPath of protectedFiles) {
      const source = readFileSync(resolve(process.cwd(), relPath), "utf8");
      const lines = source.split("\n");
      lines.forEach((line, index) => {
        if (line.includes("linear-gradient")) {
          throw new Error(`Found unexpected linear-gradient in ${relPath}:${index + 1}: ${line.trim()}`);
        }
      });
    }
  });

  it("layers global anchor typography and color rules in Tailwind base layer so utility classes take precedence", () => {
    const globalsCss = readFileSync(resolve(process.cwd(), "src/app/globals.css"), "utf8");
    const toolsPage = readFileSync(resolve(process.cwd(), "src/app/(protected)/tools/page.tsx"), "utf8");

    // Global anchor typography and color rules must be inside @layer base
    expect(globalsCss).toMatch(
      /@layer\s+base\s*\{[\s\S]*?\ba\s*\{[\s\S]*?color:\s*var\(--color-primary-800\)/,
    );
    expect(globalsCss).toMatch(
      /@layer\s+base\s*\{[\s\S]*?\ba:hover\s*\{[\s\S]*?color:\s*var\(--color-primary-900\)/,
    );

    // No unlayered top-level anchor rules outside @layer
    const strippedLayerBase = globalsCss.replace(/@layer\s+base\s*\{[\s\S]*?\n\}/g, "");
    expect(strippedLayerBase).not.toMatch(/(?:^|\n)\s*a\s*\{/);
    expect(strippedLayerBase).not.toMatch(/(?:^|\n)\s*a:hover\s*\{/);

    // Tools CTA buttons must not use !important hacks
    expect(toolsPage).not.toMatch(/!\s*important/i);
    expect(toolsPage).not.toMatch(/!\b(?:text|bg|border)-/);
  });
});

import React from "react";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { Button } from "../components/button";
import { NotificationProvider, useNotification } from "../components/notification-provider";
import { Skeleton } from "../components/skeleton";
import { SelectField, TextField, TextareaField } from "../components/ui/field";
import { I18nProvider } from "../components/i18n-provider";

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
        <TextField label="Amount" helperText="Use the account currency" error="Amount is required" defaultValue="" />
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
    expect(screen.getByRole("button", { name: "Dismiss notification" })).toHaveClass("h-11", "w-11");
    await user.click(screen.getByRole("button", { name: "Undo" }));

    await waitFor(() => expect(onAction).toHaveBeenCalledTimes(1));
  });

  it("keeps skeleton API minimal while using the new neutral surface treatment", () => {
    const { container } = render(<Skeleton className="h-6 w-24" />);
    expect(container.firstChild).toHaveClass("animate-pulse");
    expect(container.firstChild).toHaveClass("bg-[var(--color-surface-muted)]");
    expect(container.firstChild).toHaveClass("h-6");
  });
});

import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { it, expect, vi } from "vitest";
import { MailCandidateDiscardDialog } from "../features/mail-import/MailCandidateDiscardDialog";

it("blocks Escape and cancellation only while the discard is pending", async () => {
  const user = userEvent.setup();
  const props = {
    title: "Discard",
    description: "Confirm discard",
    cancelLabel: "Cancel",
    confirmLabel: "Confirm",
    onCancel: vi.fn(),
    onConfirm: vi.fn(),
  };
  const { rerender } = render(<MailCandidateDiscardDialog {...props} busy />);
  expect(screen.getByRole("button", { name: "Cancel" })).toBeDisabled();
  await user.click(screen.getByRole("dialog"));
  await user.keyboard("{Escape}");
  expect(props.onCancel).not.toHaveBeenCalled();
  rerender(<MailCandidateDiscardDialog {...props} busy={false} />);
  await user.keyboard("{Escape}");
  expect(props.onCancel).toHaveBeenCalledTimes(1);
});

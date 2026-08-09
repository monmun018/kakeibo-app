import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({ getCandidate: vi.fn(), patchCandidate: vi.fn(), candidateAction: vi.fn() }));
const t = (key: string) => key;
vi.mock("../features/mail-import/api", () => api);
vi.mock("../components/i18n-provider", () => ({ useI18n: () => ({ t }) }));
vi.mock("../components/notification-provider", () => ({ useNotification: () => ({ success: vi.fn() }) }));

import { MailCandidateDetail } from "../features/mail-import/MailCandidateDetail";

describe("Mail candidate detail", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.getCandidate.mockResolvedValue({ id: "candidate-1", status: "PENDING_REVIEW", version: 3, amount: 100, transactionDate: "2026-08-09", merchant: "Mercari", accountId: "account-1", categoryId: null, note: "" });
    api.patchCandidate.mockRejectedValue({ code: "CONFLICT", message: "Changed elsewhere" });
  });

  it("sends expectedVersion and keeps a stale-version recovery message inline", async () => {
    render(<MailCandidateDetail candidateId="candidate-1" />);
    await userEvent.clear(await screen.findByLabelText("mailImport.detail.merchant"));
    await userEvent.type(screen.getByLabelText("mailImport.detail.merchant"), "Updated merchant");
    await userEvent.click(screen.getByRole("button", { name: "common.saveChanges" }));
    await waitFor(() => expect(api.patchCandidate).toHaveBeenCalledWith("candidate-1", expect.objectContaining({ expectedVersion: 3, merchant: "Updated merchant" })));
    expect(await screen.findByText("Changed elsewhere")).toBeInTheDocument();
  });
});

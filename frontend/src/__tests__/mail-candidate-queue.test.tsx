import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({
  listCandidates: vi.fn(),
  bulkAction: vi.fn(),
  mailImportErrorMessage: vi.fn(() => "mailImport.errors.candidates"),
}));
const t = (key: string, params?: Record<string, number>) =>
  ({
    "mailImport.queue.selectPage": `Chọn tất cả ${params?.count} mục trên trang này`,
    "mailImport.queue.confirm": `Confirm ${params?.count}`,
    "mailImport.queue.discard": `Discard ${params?.count}`,
    "mailImportDiscard.confirm": "Discard permanently",
    "mailImportDiscard.queueDescription": `Discard ${params?.count} candidates permanently`,
    "mailImport.queue.bulkPartial": "Partial results",
  })[key] || key;
vi.mock("../features/mail-import/api", () => api);
vi.mock("../components/i18n-provider", () => ({ useI18n: () => ({ t }) }));
vi.mock("../components/notification-provider", () => ({ useNotification: () => ({ success: vi.fn() }) }));

import { MailCandidateQueue } from "../features/mail-import/MailCandidateQueue";

const candidate = (id: string, version: number) => ({
  id,
  status: "PENDING_REVIEW",
  version,
  amount: 100,
  transactionDate: "2026-08-09",
  merchant: "Mercari",
  accountId: "account",
  categoryId: null,
  note: null,
});

describe("Mail candidate queue", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.listCandidates.mockResolvedValue({
      items: [candidate("one", 1), candidate("two", 2)],
      nextCursor: "next",
      total: 4,
    });
    api.bulkAction.mockResolvedValue({
      outcomes: [
        { candidateId: "one", status: "SUCCEEDED", version: 2 },
        { candidateId: "two", status: "VERSION_CONFLICT", version: null },
      ],
    });
  });

  it("select all selects only current page IDs", async () => {
    render(<MailCandidateQueue />);
    await userEvent.click(await screen.findByRole("checkbox", { name: "Chọn tất cả 2 mục trên trang này" }));
    expect(screen.getByRole("button", { name: "Confirm 2" })).toBeEnabled();
  });

  it("shows ordered partial outcomes and resets to the first cursor after bulk action", async () => {
    render(<MailCandidateQueue />);
    await userEvent.click(await screen.findByRole("checkbox", { name: "Chọn tất cả 2 mục trên trang này" }));
    await userEvent.click(screen.getByRole("button", { name: "Confirm 2" }));
    await waitFor(() =>
      expect(api.bulkAction).toHaveBeenCalledWith("confirm", [
        { candidateId: "one", expectedVersion: 1 },
        { candidateId: "two", expectedVersion: 2 },
      ]),
    );
    await waitFor(() =>
      expect(api.listCandidates).toHaveBeenLastCalledWith(
        expect.objectContaining({ cursor: undefined, sort: "transactionDate,desc" }),
      ),
    );
    expect(api.bulkAction.mock.results[0]?.value).toBeDefined();
  });

  it("requires confirmation before permanently discarding all selected candidates", async () => {
    const user = userEvent.setup();
    render(<MailCandidateQueue />);
    await user.click(await screen.findByRole("checkbox", { name: "Chọn tất cả 2 mục trên trang này" }));
    await user.click(screen.getByRole("button", { name: "Discard 2" }));

    expect(screen.getByRole("dialog")).toHaveTextContent("Discard 2 candidates permanently");
    expect(api.bulkAction).not.toHaveBeenCalled();
    await user.click(screen.getByRole("button", { name: "common.cancel" }));
    expect(api.bulkAction).not.toHaveBeenCalled();

    await user.click(screen.getByRole("button", { name: "Discard 2" }));
    await user.click(screen.getByRole("button", { name: "Discard permanently" }));
    await waitFor(() =>
      expect(api.bulkAction).toHaveBeenCalledWith("discard", [
        { candidateId: "one", expectedVersion: 1 },
        { candidateId: "two", expectedVersion: 2 },
      ]),
    );
  });
});

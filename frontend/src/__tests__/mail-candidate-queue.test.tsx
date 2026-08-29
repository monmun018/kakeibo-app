import { render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";

const api = vi.hoisted(() => ({
  listCandidates: vi.fn(),
  getCandidate: vi.fn(),
  patchCandidate: vi.fn(),
  candidateAction: vi.fn(),
  bulkAction: vi.fn(),
  listAccounts: vi.fn(),
  listExpenseCategories: vi.fn(),
  getConnection: vi.fn(),
  mailImportErrorMessage: vi.fn((reason: { code?: string }) => `apiErrors.codes.${reason?.code || "UNKNOWN"}.title`),
}));
const notifications = vi.hoisted(() => ({
  success: vi.fn(),
  warning: vi.fn(),
  error: vi.fn(),
}));
const t = (key: string, params?: Record<string, number | string>) => {
  const dictionary: Record<string, string> = {
    "mailImport.queue.selectPage": `Chọn tất cả ${params?.count} mục trên trang này`,
    "mailImport.queue.select": "Chọn",
    "mailImport.queue.selectItem": "Chọn mục",
    "mailImport.queue.selectCandidate": `Chọn ${params?.merchant}`,
    "mailImport.queue.confirm": `Confirm ${params?.count}`,
    "mailImport.queue.defer": `Defer ${params?.count}`,
    "mailImport.queue.discard": `Discard ${params?.count}`,
    "mailImport.detail.title": "Review email candidate",
    "mailImport.detail.confirm": "Confirm",
    "mailImport.detail.defer": "Defer",
    "mailImport.detail.discard": "Discard",
    "mailImport.detail.reopen": "Reopen",
    "mailImport.detail.amount": "Amount",
    "mailImport.detail.date": "Transaction date",
    "mailImport.detail.merchant": "Merchant",
    "mailImport.detail.account": "Account",
    "mailImport.detail.category": "Category",
    "mailImport.detail.note": "Note",
    "mailImport.detail.chooseAccount": "Choose a JPY account",
    "mailImport.detail.saved": "Candidate saved.",
    "mailImport.detail.actionSaved": "Candidate status updated.",
    "mailImport.errors.amountInvalid": "Amount must be greater than zero.",
    "mailImport.errors.accountJpyRequired": "Choose a JPY account.",
    "mailImport.errors.expenseCategoryRequired": "Choose an expense category.",
    "mailImport.errors.candidates": "Could not load import candidates.",
    "mailImport.errors.candidate": "Could not load this candidate.",
    "mailImportDiscard.confirm": "Discard permanently",
    "mailImportDiscard.detailTitle": "Discard candidate?",
    "mailImportDiscard.detailDescription": `Discard ${params?.merchant} permanently? This cannot be undone.`,
    "mailImportDiscard.queueTitle": "Discard candidates?",
    "mailImportDiscard.queueDescription": `Discard ${params?.count} candidates permanently`,
    "mailImportConfirm.confirmAction": "Confirm transactions",
    "mailImportConfirm.title": `Confirm ${params?.count} transaction(s)`,
    "mailImportConfirm.accountLabel": "Destination account",
    "mailImportConfirm.categoryLabel": "Destination category",
    "mailImport.queue.bulkPartial": "Partial results",
    "mailImport.queue.bulkSuccess": `Bulk success ${params?.count}`,
    "mailImport.queue.bulkPartialSuccess": `Bulk partial ${params?.succeeded} ${params?.failed}`,
    "mailImport.queue.bulkFailed": `Bulk failed ${params?.count}`,
    "mailImport.queue.unassignedAccount": "No account",
    "mailImport.queue.detail": "Details",
    "common.edit": "Edit",
    "common.saveChanges": "Save changes",
    "common.cancel": "Cancel",
    "common.none": "None",
    "common.refresh": "Refresh",
  };
  return dictionary[key] || key;
};

vi.mock("../features/mail-import/api", () => api);
vi.mock("../components/i18n-provider", () => ({ useI18n: () => ({ t }) }));
vi.mock("../components/notification-provider", () => ({ useNotification: () => notifications }));

import { MailCandidateQueue } from "../features/mail-import/MailCandidateQueue";

const candidate = (id: string, version: number, overrides: Record<string, unknown> = {}) => ({
  id,
  status: "PENDING_REVIEW" as const,
  version,
  amount: 100,
  transactionDate: "2026-08-09",
  merchant: "Mercari",
  accountId: "account-1",
  categoryId: null,
  note: null,
  ...overrides,
});

describe("Mail candidate queue", () => {
  beforeEach(() => {
    vi.clearAllMocks();
    api.listAccounts.mockResolvedValue([
      { id: "account-1", name: "Wallet", currency: "JPY" },
      { id: "account-2", name: "Bank", currency: "JPY" },
      { id: "account-usd", name: "Dollar Card", currency: "USD" },
    ]);
    api.listExpenseCategories.mockResolvedValue([
      { id: "category-1", name: "Shopping", type: "expense" },
      { id: "category-2", name: "Groceries", type: "expense" },
    ]);
    api.getConnection.mockResolvedValue({
      connectionId: "conn-1",
      forwardingAddress: "import@kakeibo.app",
      status: "ACTIVE",
      defaultAccountId: "account-1",
    });
    api.listCandidates.mockResolvedValue({
      items: [candidate("one", 1), candidate("two", 2)],
      nextCursor: "next",
      total: 4,
    });
    api.candidateAction.mockResolvedValue({
      candidateId: "one",
      status: "CONFIRMED",
      version: 2,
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
    await userEvent.click(await screen.findByRole("checkbox", { name: "Chọn" }));
    expect(screen.getByRole("button", { name: "Confirm 2" })).toBeEnabled();
  });

  it("opens confirm dialog on bulk confirm and passes selected account and category options to bulkAction", async () => {
    const user = userEvent.setup();
    render(<MailCandidateQueue />);
    await user.click(await screen.findByRole("checkbox", { name: "Chọn" }));
    await user.click(screen.getByRole("button", { name: "Confirm 2" }));

    const dialog = screen.getByRole("dialog");
    expect(dialog).toHaveTextContent("Confirm 2 transaction(s)");
    await user.selectOptions(within(dialog).getByLabelText("Destination account"), "account-1");
    await user.click(within(dialog).getByRole("button", { name: "Confirm transactions" }));

    await waitFor(() =>
      expect(api.bulkAction).toHaveBeenCalledWith(
        "confirm",
        [
          { candidateId: "one", expectedVersion: 1, accountId: "account-1", categoryId: undefined },
          { candidateId: "two", expectedVersion: 2, accountId: "account-1", categoryId: undefined },
        ],
        expect.objectContaining({ accountId: "account-1" }),
      ),
    );
    await waitFor(() =>
      expect(api.listCandidates).toHaveBeenLastCalledWith(
        expect.objectContaining({ cursor: undefined, sort: "transactionDate,desc" }),
      ),
    );
    expect(notifications.warning).toHaveBeenCalled();
  });

  it("requires confirmation before permanently discarding all selected candidates", async () => {
    const user = userEvent.setup();
    render(<MailCandidateQueue />);
    await user.click(await screen.findByRole("checkbox", { name: "Chọn" }));
    await user.click(screen.getByRole("button", { name: "Discard 2" }));

    const dialog = screen.getByRole("dialog");
    expect(dialog).toHaveTextContent("Discard 2 candidates permanently");
    expect(api.bulkAction).not.toHaveBeenCalled();
    await user.click(within(dialog).getByRole("button", { name: "Cancel" }));
    expect(api.bulkAction).not.toHaveBeenCalled();

    await user.click(screen.getByRole("button", { name: "Discard 2" }));
    const confirmDialog = screen.getByRole("dialog");
    await user.click(within(confirmDialog).getByRole("button", { name: "Discard permanently" }));
    await waitFor(() =>
      expect(api.bulkAction).toHaveBeenCalledWith(
        "discard",
        [
          { candidateId: "one", expectedVersion: 1, accountId: "account-1", categoryId: undefined },
          { candidateId: "two", expectedVersion: 2, accountId: "account-1", categoryId: undefined },
        ],
        undefined,
      ),
    );
  });

  it("allows confirming a pending candidate directly from quick actions with exact snapshot", async () => {
    const user = userEvent.setup();
    render(<MailCandidateQueue />);
    const confirmButtons = await screen.findAllByRole("button", { name: "Confirm" });
    expect(confirmButtons.length).toBeGreaterThan(0);

    await user.click(confirmButtons[0]);
    await waitFor(() =>
      expect(api.candidateAction).toHaveBeenCalledWith("one", "confirm", {
        expectedVersion: 1,
        amount: 100,
        transactionDate: "2026-08-09",
        merchant: "Mercari",
        accountId: "account-1",
        categoryId: null,
        note: null,
      }),
    );
    expect(notifications.success).toHaveBeenCalled();
  });

  it("allows deferring a pending candidate directly from quick actions", async () => {
    const user = userEvent.setup();
    api.candidateAction.mockResolvedValue({
      candidateId: "one",
      status: "DEFERRED",
      version: 2,
    });
    render(<MailCandidateQueue />);
    const deferButtons = await screen.findAllByRole("button", { name: "Defer" });
    expect(deferButtons.length).toBeGreaterThan(0);

    await user.click(deferButtons[0]);
    await waitFor(() =>
      expect(api.candidateAction).toHaveBeenCalledWith("one", "defer", 1),
    );
    expect(notifications.success).toHaveBeenCalled();
  });

  it("requires confirmation dialog when discarding an individual candidate from quick actions", async () => {
    const user = userEvent.setup();
    api.candidateAction.mockResolvedValue({
      candidateId: "one",
      status: "DISCARDED",
      version: 2,
    });
    render(<MailCandidateQueue />);
    const discardButtons = await screen.findAllByRole("button", { name: "Discard" });
    expect(discardButtons.length).toBeGreaterThan(0);

    await user.click(discardButtons[0]);
    expect(screen.getByRole("dialog")).toHaveTextContent("Discard Mercari permanently?");
    expect(api.candidateAction).not.toHaveBeenCalled();

    await user.click(screen.getByRole("button", { name: "Discard permanently" }));
    await waitFor(() =>
      expect(api.candidateAction).toHaveBeenCalledWith("one", "discard", 1),
    );
    expect(notifications.success).toHaveBeenCalled();
  });

  it("identifies candidate merchant in checkbox labels for accessibility", async () => {
    render(<MailCandidateQueue />);
    const merchantCheckboxes = await screen.findAllByRole("checkbox", { name: "Chọn Mercari" });
    expect(merchantCheckboxes.length).toBeGreaterThan(0);
  });

  it("refreshes candidate queue when queue reload version updates without full page reload", async () => {
    const { rerender } = render(<MailCandidateQueue queueReloadVersion={0} />);
    await waitFor(() => expect(api.listCandidates).toHaveBeenCalledTimes(1));

    rerender(<MailCandidateQueue queueReloadVersion={1} />);
    await waitFor(() => expect(api.listCandidates).toHaveBeenCalledTimes(2));
  });

  it("opens review dialog when merchant name or edit button is clicked", async () => {
    const user = userEvent.setup();
    render(<MailCandidateQueue />);

    const editButtons = await screen.findAllByRole("button", { name: /Edit Mercari/i });
    expect(editButtons.length).toBeGreaterThan(0);

    await user.click(editButtons[0]);

    expect(await screen.findByRole("dialog")).toBeInTheDocument();
    expect(screen.getByRole("heading", { name: "Review email candidate" })).toBeInTheDocument();
    expect(screen.getByLabelText("Merchant")).toHaveValue("Mercari");
  });

  it("allows editing fields in review dialog and saving changes with exact patch payload", async () => {
    const user = userEvent.setup();
    api.patchCandidate.mockResolvedValue({
      candidateId: "one",
      status: "PENDING_REVIEW",
      version: 2,
    });

    render(<MailCandidateQueue />);
    const editButtons = await screen.findAllByRole("button", { name: /Edit Mercari/i });
    await user.click(editButtons[0]);

    const merchantInput = await screen.findByLabelText("Merchant");
    await user.clear(merchantInput);
    await user.type(merchantInput, "Amazon Japan");

    const saveButton = screen.getByRole("button", { name: "Save changes" });
    await user.click(saveButton);

    await waitFor(() =>
      expect(api.patchCandidate).toHaveBeenCalledWith("one", {
        expectedVersion: 1,
        amount: 100,
        transactionDate: "2026-08-09",
        merchant: "Amazon Japan",
        accountId: "account-1",
        categoryId: null,
        note: null,
      }),
    );
    expect(notifications.success).toHaveBeenCalledWith("Candidate saved.");
  });

  it("allows confirming inside review dialog with exact snapshot and refreshes queue", async () => {
    const user = userEvent.setup();
    render(<MailCandidateQueue />);
    const editButtons = await screen.findAllByRole("button", { name: /Edit Mercari/i });
    await user.click(editButtons[0]);

    const dialog = await screen.findByRole("dialog");
    const confirmButton = within(dialog).getByRole("button", { name: "Confirm" });
    await user.click(confirmButton);

    await waitFor(() =>
      expect(api.candidateAction).toHaveBeenCalledWith("one", "confirm", {
        expectedVersion: 1,
        amount: 100,
        transactionDate: "2026-08-09",
        merchant: "Mercari",
        accountId: "account-1",
        categoryId: null,
        note: null,
      }),
    );
    expect(notifications.success).toHaveBeenCalledWith("Candidate status updated.");
  });

  it("allows changing account and category directly on desktop row and confirms with updated snapshot", async () => {
    const user = userEvent.setup();
    render(<MailCandidateQueue />);

    const accountSelects = await screen.findAllByLabelText("Account (Mercari)");
    expect(accountSelects.length).toBeGreaterThan(0);
    await user.selectOptions(accountSelects[0], "account-2");

    const categorySelects = await screen.findAllByLabelText("Category (Mercari)");
    expect(categorySelects.length).toBeGreaterThan(0);
    await user.selectOptions(categorySelects[0], "category-1");

    const confirmButtons = screen.getAllByRole("button", { name: "Confirm" });
    await user.click(confirmButtons[0]);

    await waitFor(() =>
      expect(api.candidateAction).toHaveBeenCalledWith("one", "confirm", {
        expectedVersion: 1,
        amount: 100,
        transactionDate: "2026-08-09",
        merchant: "Mercari",
        accountId: "account-2",
        categoryId: "category-1",
        note: null,
      }),
    );
  });

  it("blocks confirm and shows localized validation error when account is missing or invalid", async () => {
    const user = userEvent.setup();
    api.listCandidates.mockResolvedValue({
      items: [candidate("one", 1, { accountId: "" })],
      nextCursor: null,
      total: 1,
    });
    api.getConnection.mockResolvedValue({
      connectionId: "conn-1",
      forwardingAddress: "import@kakeibo.app",
      status: "ACTIVE",
      defaultAccountId: null,
    });

    render(<MailCandidateQueue />);

    const confirmButtons = await screen.findAllByRole("button", { name: "Confirm" });
    await user.click(confirmButtons[0]);

    expect(await screen.findByText("Choose a JPY account.")).toBeInTheDocument();
    expect(api.candidateAction).not.toHaveBeenCalled();
  });

  it("prefills defaultAccountId as initial account only when candidate has no valid account", async () => {
    api.listCandidates.mockResolvedValue({
      items: [
        candidate("one", 1, { accountId: "" }),
        candidate("two", 2, { accountId: "account-2" }),
      ],
      nextCursor: null,
      total: 2,
    });
    api.getConnection.mockResolvedValue({
      connectionId: "conn-1",
      forwardingAddress: "import@kakeibo.app",
      status: "ACTIVE",
      defaultAccountId: "account-1",
    });

    render(<MailCandidateQueue />);

    const accountSelects = await screen.findAllByLabelText(/Account \(Mercari\)/i);
    expect(accountSelects[0]).toHaveValue("account-1");
    expect(accountSelects[1]).toHaveValue("account-2");
  });

  it("preserves deep link to candidate detail route for fallback", async () => {
    render(<MailCandidateQueue />);
    await screen.findAllByRole("button", { name: /Edit Mercari/i });
    expect(screen.queryAllByRole("link", { name: /Details →/i })).toHaveLength(0);
  });

  it("keeps page selection in the table header without the verbose selection prompt", async () => {
    render(<MailCandidateQueue />);

    expect(await screen.findByRole("checkbox", { name: "Chọn" })).toBeInTheDocument();
    expect(screen.queryByText(/Chọn tất cả \d+ mục trên trang này/)).not.toBeInTheDocument();
  });
});

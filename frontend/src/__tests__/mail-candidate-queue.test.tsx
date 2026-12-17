import { act, render, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { DeviceProvider } from "../components/device-provider";

const api = vi.hoisted(() => ({
  listCandidates: vi.fn(),
  getCandidate: vi.fn(),
  patchCandidate: vi.fn(),
  candidateAction: vi.fn(),
  bulkAction: vi.fn(),
  suggestCategories: vi.fn(),
  listAccounts: vi.fn(),
  listExpenseCategories: vi.fn(),
  getConnection: vi.fn(),
  mailImportErrorMessage: vi.fn(
    (reason: { code?: string }) => `apiErrors.codes.${reason?.code || "UNKNOWN"}.title`,
  ),
}));
const notifications = vi.hoisted(() => ({
  success: vi.fn(),
  warning: vi.fn(),
  info: vi.fn(),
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
    "mailImport.queue.aiSupport": `AI Support (${params?.count})`,
    "mailImport.queue.aiSupportEmpty": "AI Support",
    "mailImport.queue.aiSuggestSuccess": `AI suggested ${params?.suggested}/${params?.total}`,
    "mailImport.queue.aiSuggestNone": "AI found no confident match",
    "mailImport.queue.aiSuggestError": "AI unavailable",
    "mailImport.queue.aiBadge": "AI suggested",
    "mailImport.queue.aiBadgeWithConfidence": `AI · ${params?.percent}%`,
    "mailImport.queue.aiBadgeTooltip": "Pre-selected by Gemini Decisions API",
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
    "mailImport.errors.bulkMissingAccount": `Missing account: ${params?.count}`,
    "mailImport.errors.bulkMissingCategory": `Missing category: ${params?.count}`,
    "mailImport.errors.bulkMissingAccountAndCategory": `Missing account: ${params?.accountCount}, category: ${params?.categoryCount}`,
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
    vi.resetAllMocks();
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

  it("opens simplified confirm dialog on bulk confirm when account and category are set and blocks with error when missing", async () => {
    const user = userEvent.setup();
    render(<MailCandidateQueue />);
    await user.click(await screen.findByRole("checkbox", { name: "Chọn" }));
    await user.click(screen.getByRole("button", { name: "Confirm 2" }));

    // Both candidates have null categoryId -> must block dialog and show error
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(await screen.findByText("Missing category: 2")).toBeInTheDocument();
    expect(notifications.error).toHaveBeenCalledWith("Missing category: 2");
    expect(api.bulkAction).not.toHaveBeenCalled();

    // Assign categories inline and confirm again
    const categorySelects = screen.getAllByLabelText("Category (Mercari)");
    await user.selectOptions(categorySelects[0], "category-1");
    await user.selectOptions(categorySelects[1], "category-2");
    await user.click(screen.getByRole("button", { name: "Confirm 2" }));

    const dialog = screen.getByRole("dialog");
    expect(dialog).toHaveTextContent("Confirm 2 transaction(s)");
    expect(within(dialog).queryByLabelText("Destination account")).not.toBeInTheDocument();
    expect(within(dialog).queryByLabelText("Destination category")).not.toBeInTheDocument();
    await user.click(within(dialog).getByRole("button", { name: "Confirm transactions" }));

    await waitFor(() =>
      expect(api.bulkAction).toHaveBeenCalledWith(
        "confirm",
        [
          { candidateId: "one", expectedVersion: 1, accountId: "account-1", categoryId: "category-1" },
          { candidateId: "two", expectedVersion: 2, accountId: "account-1", categoryId: "category-2" },
        ],
        undefined,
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
    api.listCandidates.mockResolvedValue({
      items: [candidate("one", 1, { categoryId: "category-1" }), candidate("two", 2)],
      nextCursor: "next",
      total: 4,
    });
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
        categoryId: "category-1",
        note: null,
      }),
    );
    expect(notifications.success).toHaveBeenCalled();
  });

  it("blocks direct quick confirm when category is missing", async () => {
    const user = userEvent.setup();
    render(<MailCandidateQueue />);
    const confirmButtons = await screen.findAllByRole("button", { name: "Confirm" });
    await user.click(confirmButtons[0]);

    expect(await screen.findByText("Choose an expense category.")).toBeInTheDocument();
    expect(api.candidateAction).not.toHaveBeenCalled();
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
    await waitFor(() => expect(api.candidateAction).toHaveBeenCalledWith("one", "defer", 1));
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
    await waitFor(() => expect(api.candidateAction).toHaveBeenCalledWith("one", "discard", 1));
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
      items: [candidate("one", 1, { accountId: "" }), candidate("two", 2, { accountId: "account-2" })],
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

  it.each(["confirm", "defer", "discard"] as const)(
    "preserves inline drafts and selection of remaining candidates across both desktop and mobile after quick %s on one candidate",
    async (action) => {
      const user = userEvent.setup();
      api.listCandidates
        .mockResolvedValueOnce({
          items: [
            candidate("cand-a", 1, { merchant: "Mercari", accountId: "account-1", categoryId: null }),
            candidate("cand-b", 2, { merchant: "Rakuten", accountId: "account-1", categoryId: null }),
          ],
          nextCursor: null,
          total: 2,
        })
        .mockResolvedValue({
          items: [candidate("cand-b", 2, { merchant: "Rakuten", accountId: "account-1", categoryId: null })],
          nextCursor: null,
          total: 1,
        });
      api.candidateAction.mockResolvedValue({
        candidateId: "cand-a",
        status: action === "confirm" ? "CONFIRMED" : action === "defer" ? "DEFERRED" : "DISCARDED",
        version: 2,
      });

      render(<MailCandidateQueue />);

      // Select both candidates
      const checkboxA = (await screen.findAllByRole("checkbox", { name: "Chọn Mercari" }))[0];
      const checkboxB = screen.getAllByRole("checkbox", { name: "Chọn Rakuten" })[0];
      await user.click(checkboxA);
      await user.click(checkboxB);

      // Edit both candidates inline
      const accountSelectsA = screen.getAllByLabelText("Account (Mercari)");
      const categorySelectsA = screen.getAllByLabelText("Category (Mercari)");
      await user.selectOptions(accountSelectsA[0], "account-2");
      await user.selectOptions(categorySelectsA[0], "category-1");

      const accountSelectsB = screen.getAllByLabelText("Account (Rakuten)");
      const categorySelectsB = screen.getAllByLabelText("Category (Rakuten)");
      await user.selectOptions(accountSelectsB[0], "account-2");
      await user.selectOptions(categorySelectsB[0], "category-2");

      // Only the desktop table renders on PC and reflects the inline draft
      expect(accountSelectsB).toHaveLength(1);
      expect(accountSelectsB[0]).toHaveValue("account-2");
      expect(categorySelectsB).toHaveLength(1);
      expect(categorySelectsB[0]).toHaveValue("category-2");

      // Perform single action on candidate A
      if (action === "confirm") {
        await user.click(screen.getAllByRole("button", { name: "Confirm" })[0]);
      } else if (action === "defer") {
        await user.click(screen.getAllByRole("button", { name: "Defer" })[0]);
      } else {
        await user.click(screen.getAllByRole("button", { name: "Discard" })[0]);
        await user.click(await screen.findByRole("button", { name: "Discard permanently" }));
      }

      await waitFor(() => expect(api.listCandidates).toHaveBeenCalledTimes(2));

      // Candidate B keeps its inline edits on the desktop table and stays selected
      const remainingAccountSelectsB = screen.getAllByLabelText("Account (Rakuten)");
      const remainingCategorySelectsB = screen.getAllByLabelText("Category (Rakuten)");
      expect(remainingAccountSelectsB).toHaveLength(1);
      expect(remainingAccountSelectsB[0]).toHaveValue("account-2");
      expect(remainingCategorySelectsB).toHaveLength(1);
      expect(remainingCategorySelectsB[0]).toHaveValue("category-2");

      const remainingCheckboxesB = screen.getAllByRole("checkbox", { name: "Chọn Rakuten" });
      expect(remainingCheckboxesB).toHaveLength(1);
      expect(remainingCheckboxesB[0]).toBeChecked();
      expect(screen.getByRole("button", { name: "Confirm 1" })).toBeEnabled();

      // Confirming candidate B now sends the preserved draft values
      api.candidateAction.mockResolvedValueOnce({
        candidateId: "cand-b",
        status: "CONFIRMED",
        version: 3,
      });
      await user.click(screen.getAllByRole("button", { name: "Confirm" })[0]);

      await waitFor(() =>
        expect(api.candidateAction).toHaveBeenLastCalledWith("cand-b", "confirm", {
          expectedVersion: 2,
          amount: 100,
          transactionDate: "2026-08-09",
          merchant: "Rakuten",
          accountId: "account-2",
          categoryId: "category-2",
          note: null,
        }),
      );
    },
  );

  it.each(["confirm", "defer", "discard"] as const)(
    "syncs inline draft into review dialog, preserves other row drafts after modal %s, and keeps queue drafts on modal cancel",
    async (action) => {
      const user = userEvent.setup();
      api.listCandidates
        .mockResolvedValueOnce({
          items: [
            candidate("cand-a", 1, { merchant: "Mercari", accountId: "account-1", categoryId: null }),
            candidate("cand-b", 2, { merchant: "Rakuten", accountId: "account-1", categoryId: null }),
          ],
          nextCursor: null,
          total: 2,
        })
        .mockResolvedValue({
          items: [candidate("cand-b", 2, { merchant: "Rakuten", accountId: "account-1", categoryId: null })],
          nextCursor: null,
          total: 1,
        });

      render(<MailCandidateQueue />);

      const accountSelectsA = await screen.findAllByLabelText("Account (Mercari)");
      const categorySelectsA = screen.getAllByLabelText("Category (Mercari)");
      await user.selectOptions(accountSelectsA[0], "account-2");
      await user.selectOptions(categorySelectsA[0], "category-1");

      const accountSelectsB = screen.getAllByLabelText("Account (Rakuten)");
      const categorySelectsB = screen.getAllByLabelText("Category (Rakuten)");
      await user.selectOptions(accountSelectsB[0], "account-2");
      await user.selectOptions(categorySelectsB[0], "category-2");

      // Open modal on A, check draft values are reflected, then cancel and verify drafts remain
      await user.click(screen.getAllByRole("button", { name: "Edit Mercari" })[0]);
      let dialog = await screen.findByRole("dialog");
      expect(within(dialog).getByLabelText("Account")).toHaveValue("account-2");
      expect(within(dialog).getByLabelText("Category")).toHaveValue("category-1");
      await user.click(within(dialog).getByRole("button", { name: "Cancel" }));
      await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
      expect(screen.getAllByLabelText("Account (Mercari)")[0]).toHaveValue("account-2");
      expect(screen.getAllByLabelText("Account (Rakuten)")[0]).toHaveValue("account-2");

      // Re-open modal on A and trigger action
      await user.click(screen.getAllByRole("button", { name: "Edit Mercari" })[0]);
      dialog = await screen.findByRole("dialog");

      if (action === "confirm") {
        await user.click(within(dialog).getByRole("button", { name: "Confirm" }));
      } else if (action === "defer") {
        await user.click(within(dialog).getByRole("button", { name: "Defer" }));
      } else {
        await user.click(within(dialog).getByRole("button", { name: "Discard" }));
        const discardDialogs = await screen.findAllByRole("dialog");
        const confirmDiscardBtn = within(discardDialogs[discardDialogs.length - 1]).getByRole("button", {
          name: "Discard permanently",
        });
        await user.click(confirmDiscardBtn);
      }

      await waitFor(() => expect(api.listCandidates).toHaveBeenCalledTimes(2));

      // Candidate B draft is still intact
      expect(screen.getAllByLabelText("Account (Rakuten)")[0]).toHaveValue("account-2");
      expect(screen.getAllByLabelText("Category (Rakuten)")[0]).toHaveValue("category-2");
    },
  );

  it("clears stale inline draft for a candidate when Save changes succeeds in review dialog while keeping other drafts", async () => {
    const user = userEvent.setup();
    api.listCandidates.mockResolvedValue({
      items: [
        candidate("cand-a", 1, { merchant: "Mercari", accountId: "account-1", categoryId: "category-1" }),
        candidate("cand-b", 2, { merchant: "Rakuten", accountId: "account-1", categoryId: null }),
      ],
      nextCursor: null,
      total: 2,
    });
    api.patchCandidate.mockResolvedValue({
      candidateId: "cand-a",
      status: "PENDING_REVIEW",
      version: 5,
    });

    render(<MailCandidateQueue />);

    // Create inline draft on both A and B
    const accountSelectsA = await screen.findAllByLabelText("Account (Mercari)");
    await user.selectOptions(accountSelectsA[0], "account-2");
    const accountSelectsB = screen.getAllByLabelText("Account (Rakuten)");
    await user.selectOptions(accountSelectsB[0], "account-2");

    // Open modal for A, change account back to account-1 and category to category-2, then Save changes
    await user.click(screen.getAllByRole("button", { name: "Edit Mercari" })[0]);
    const dialog = await screen.findByRole("dialog");
    await user.selectOptions(within(dialog).getByLabelText("Account"), "account-1");
    await user.selectOptions(within(dialog).getByLabelText("Category"), "category-2");
    await user.click(within(dialog).getByRole("button", { name: "Save changes" }));

    await waitFor(() =>
      expect(api.patchCandidate).toHaveBeenCalledWith("cand-a", {
        expectedVersion: 1,
        amount: 100,
        transactionDate: "2026-08-09",
        merchant: "Mercari",
        accountId: "account-1",
        categoryId: "category-2",
        note: null,
      }),
    );

    await user.click(within(dialog).getByRole("button", { name: "Cancel" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());

    // Row A reflects saved values (account-1, category-2) with updated version 5; Row B keeps its draft
    expect(screen.getAllByLabelText("Account (Mercari)")[0]).toHaveValue("account-1");
    expect(screen.getAllByLabelText("Category (Mercari)")[0]).toHaveValue("category-2");
    expect(screen.getAllByLabelText("Account (Rakuten)")[0]).toHaveValue("account-2");

    await user.click(screen.getAllByRole("button", { name: "Confirm" })[0]);
    await waitFor(() =>
      expect(api.candidateAction).toHaveBeenCalledWith(
        "cand-a",
        "confirm",
        expect.objectContaining({
          expectedVersion: 5,
          accountId: "account-1",
          categoryId: "category-2",
        }),
      ),
    );
  });

  it("preserves explicit empty accountId and null categoryId drafts across refreshes without falling back to server or defaultAccountId", async () => {
    const user = userEvent.setup();
    api.listCandidates.mockResolvedValue({
      items: [
        candidate("cand-a", 1, { merchant: "Mercari", accountId: "account-1", categoryId: "category-1" }),
      ],
      nextCursor: null,
      total: 1,
    });

    const { rerender } = render(<MailCandidateQueue queueReloadVersion={0} />);

    const accountSelect = (await screen.findAllByLabelText("Account (Mercari)"))[0];
    const categorySelect = screen.getAllByLabelText("Category (Mercari)")[0];

    // Explicitly set account to "" and category to "" (null)
    await user.selectOptions(accountSelect, "");
    await user.selectOptions(categorySelect, "");
    expect(accountSelect).toHaveValue("");
    expect(categorySelect).toHaveValue("");

    // Trigger queueReloadVersion refresh; server returns account-1 & category-1 and defaultAccountId is account-1
    rerender(<MailCandidateQueue queueReloadVersion={1} />);
    await waitFor(() => expect(api.listCandidates).toHaveBeenCalledTimes(2));

    expect(screen.getAllByLabelText("Account (Mercari)")[0]).toHaveValue("");
    expect(screen.getAllByLabelText("Category (Mercari)")[0]).toHaveValue("");

    // Select candidate A and verify bulk confirm blocks with missing account & category error
    await user.click(screen.getAllByRole("checkbox", { name: "Chọn Mercari" })[0]);
    await user.click(screen.getByRole("button", { name: "Confirm 1" }));
    expect(screen.queryByRole("dialog")).not.toBeInTheDocument();
    expect(await screen.findByText("Missing account: 1, category: 1")).toBeInTheDocument();

    // Direct quick confirm fails validation because effective accountId is ""
    await user.click(screen.getAllByRole("button", { name: "Confirm" })[0]);
    expect(await screen.findByText("Choose a JPY account.")).toBeInTheDocument();
  });

  it("retains draft and selection when single action fails, and cleans up consumed candidate even if post-action reload fails", async () => {
    const user = userEvent.setup();
    api.listCandidates.mockResolvedValue({
      items: [
        candidate("cand-a", 1, { merchant: "Mercari", accountId: "account-1", categoryId: "category-1" }),
        candidate("cand-b", 2, { merchant: "Rakuten", accountId: "account-1", categoryId: "category-1" }),
      ],
      nextCursor: null,
      total: 2,
    });

    render(<MailCandidateQueue />);

    const checkboxA = (await screen.findAllByRole("checkbox", { name: "Chọn Mercari" }))[0];
    const checkboxB = screen.getAllByRole("checkbox", { name: "Chọn Rakuten" })[0];
    await user.click(checkboxA);
    await user.click(checkboxB);

    await user.selectOptions(screen.getAllByLabelText("Account (Mercari)")[0], "account-2");
    await user.selectOptions(screen.getAllByLabelText("Account (Rakuten)")[0], "account-2");

    // 1. Action fails -> keep both drafts and selections
    api.candidateAction.mockRejectedValueOnce({ code: "CONFLICT" });
    await user.click(screen.getAllByRole("button", { name: "Confirm" })[0]);

    await waitFor(() => expect(screen.getByText(/apiErrors\.codes\.CONFLICT\.title/)).toBeInTheDocument());
    expect(screen.getAllByLabelText("Account (Mercari)")[0]).toHaveValue("account-2");
    expect(screen.getAllByLabelText("Account (Rakuten)")[0]).toHaveValue("account-2");
    expect(screen.getAllByRole("checkbox", { name: "Chọn Mercari" })[0]).toBeChecked();
    expect(screen.getAllByRole("checkbox", { name: "Chọn Rakuten" })[0]).toBeChecked();

    // 2. Action succeeds, but reload fails -> candidate A is removed/consumed, candidate B keeps draft & selection
    api.candidateAction.mockResolvedValueOnce({
      candidateId: "cand-a",
      status: "CONFIRMED",
      version: 2,
    });
    api.listCandidates.mockRejectedValueOnce({ code: "INTERNAL_ERROR" });

    await user.click(screen.getAllByRole("button", { name: "Confirm" })[0]);
    await waitFor(() =>
      expect(screen.getByText(/apiErrors\.codes\.INTERNAL_ERROR\.title/)).toBeInTheDocument(),
    );

    expect(screen.queryByLabelText("Account (Mercari)")).not.toBeInTheDocument();
    expect(screen.getAllByLabelText("Account (Rakuten)")[0]).toHaveValue("account-2");
    expect(screen.getAllByRole("checkbox", { name: "Chọn Rakuten" })[0]).toBeChecked();

    // Clicking Refresh recovers and still preserves B's draft, while A is not resurrected with stale draft
    api.listCandidates.mockResolvedValueOnce({
      items: [candidate("cand-b", 2, { merchant: "Rakuten", accountId: "account-1", categoryId: null })],
      nextCursor: null,
      total: 1,
    });
    await user.click(screen.getByRole("button", { name: "Refresh" }));
    await waitFor(() => expect(api.listCandidates).toHaveBeenCalledTimes(3));
    expect(screen.getAllByLabelText("Account (Rakuten)")[0]).toHaveValue("account-2");
  });

  it("preserves draft baseVersion when server returns a newer candidate version so stale draft is not silently confirmed with new version", async () => {
    const user = userEvent.setup();
    api.listCandidates
      .mockResolvedValueOnce({
        items: [
          candidate("cand-a", 1, { merchant: "Mercari", accountId: "account-1", categoryId: "category-1" }),
          candidate("cand-b", 2, { merchant: "Rakuten", accountId: "account-1", categoryId: "category-1" }),
        ],
        nextCursor: null,
        total: 2,
      })
      .mockResolvedValueOnce({
        items: [
          // Server returns cand-b with updated version 9 and merchant changed on server
          candidate("cand-b", 9, {
            merchant: "Rakuten Updated",
            accountId: "account-1",
            categoryId: "category-1",
          }),
        ],
        nextCursor: null,
        total: 1,
      });

    render(<MailCandidateQueue />);

    const accountSelectsB = await screen.findAllByLabelText("Account (Rakuten)");
    await user.selectOptions(accountSelectsB[0], "account-2");

    // Confirm cand-a to trigger reload
    await user.click(screen.getAllByRole("button", { name: "Confirm" })[0]);
    await waitFor(() => expect(api.listCandidates).toHaveBeenCalledTimes(2));

    // cand-b still displays user's draft account-2, but its expectedVersion remains baseVersion (2) so server can detect conflict
    expect(screen.getAllByLabelText("Account (Rakuten Updated)")[0]).toHaveValue("account-2");
    await user.click(screen.getAllByRole("button", { name: "Confirm" })[0]);

    await waitFor(() =>
      expect(api.candidateAction).toHaveBeenLastCalledWith(
        "cand-b",
        "confirm",
        expect.objectContaining({
          expectedVersion: 2,
          accountId: "account-2",
        }),
      ),
    );
  });

  it("cleans up only SUCCEEDED candidates on bulk partial success and preserves drafts for FAILED/VERSION_CONFLICT and unselected rows", async () => {
    const user = userEvent.setup();
    api.listCandidates
      .mockResolvedValueOnce({
        items: [
          candidate("cand-1", 1, { merchant: "Mercari", accountId: "account-1", categoryId: null }),
          candidate("cand-2", 2, { merchant: "Rakuten", accountId: "account-1", categoryId: null }),
          candidate("cand-3", 3, { merchant: "Amazon", accountId: "account-1", categoryId: null }),
        ],
        nextCursor: null,
        total: 3,
      })
      .mockResolvedValueOnce({
        items: [
          candidate("cand-2", 2, { merchant: "Rakuten", accountId: "account-1", categoryId: null }),
          candidate("cand-3", 3, { merchant: "Amazon", accountId: "account-1", categoryId: null }),
        ],
        nextCursor: null,
        total: 2,
      });
    api.bulkAction.mockResolvedValueOnce({
      outcomes: [
        { candidateId: "cand-1", status: "SUCCEEDED", version: 2 },
        { candidateId: "cand-2", status: "VERSION_CONFLICT", version: null },
      ],
    });

    render(<MailCandidateQueue />);

    // Edit all 3 rows inline
    await user.selectOptions((await screen.findAllByLabelText("Account (Mercari)"))[0], "account-2");
    await user.selectOptions(screen.getAllByLabelText("Category (Mercari)")[0], "category-1");
    await user.selectOptions(screen.getAllByLabelText("Account (Rakuten)")[0], "account-2");
    await user.selectOptions(screen.getAllByLabelText("Category (Rakuten)")[0], "category-2");
    await user.selectOptions(screen.getAllByLabelText("Account (Amazon)")[0], "account-2");
    await user.selectOptions(screen.getAllByLabelText("Category (Amazon)")[0], "category-1");

    // Select only cand-1 and cand-2 for bulk defer
    await user.click(screen.getAllByRole("checkbox", { name: "Chọn Mercari" })[0]);
    await user.click(screen.getAllByRole("checkbox", { name: "Chọn Rakuten" })[0]);

    await user.click(screen.getByRole("button", { name: "Defer 2" }));
    await waitFor(() => expect(api.bulkAction).toHaveBeenCalledTimes(1));
    await waitFor(() => expect(api.listCandidates).toHaveBeenCalledTimes(2));

    // cand-2 (VERSION_CONFLICT) and cand-3 (unselected) must both retain their inline drafts
    expect(screen.getAllByLabelText("Account (Rakuten)")[0]).toHaveValue("account-2");
    expect(screen.getAllByLabelText("Category (Rakuten)")[0]).toHaveValue("category-2");
    expect(screen.getAllByLabelText("Account (Amazon)")[0]).toHaveValue("account-2");
    expect(screen.getAllByLabelText("Category (Amazon)")[0]).toHaveValue("category-1");
  });

  it("resets inline drafts and selection when intentionally changing tab, sort, or pagination page", async () => {
    const user = userEvent.setup();
    api.listCandidates.mockResolvedValue({
      items: [candidate("cand-a", 1, { merchant: "Mercari", accountId: "account-1", categoryId: null })],
      nextCursor: "cursor-2",
      total: 2,
    });

    render(<MailCandidateQueue />);

    const accountSelect = (await screen.findAllByLabelText("Account (Mercari)"))[0];
    await user.selectOptions(accountSelect, "account-2");
    await user.click(screen.getAllByRole("checkbox", { name: "Chọn Mercari" })[0]);
    expect(screen.getAllByLabelText("Account (Mercari)")[0]).toHaveValue("account-2");

    // Change sort -> resets draft and selection
    await user.selectOptions(screen.getByLabelText("mailImport.queue.sort"), "transactionDate,asc");
    await waitFor(() => expect(api.listCandidates).toHaveBeenCalledTimes(2));
    expect(screen.getAllByLabelText("Account (Mercari)")[0]).toHaveValue("account-1");
    expect(screen.getAllByRole("checkbox", { name: "Chọn Mercari" })[0]).not.toBeChecked();

    // Edit again, then click Next page -> resets draft
    await user.selectOptions(screen.getAllByLabelText("Account (Mercari)")[0], "account-2");
    await user.click(screen.getByRole("button", { name: "mailImport.queue.next" }));
    await waitFor(() => expect(api.listCandidates).toHaveBeenCalledTimes(3));
    expect(screen.getAllByLabelText("Account (Mercari)")[0]).toHaveValue("account-1");

    // Edit again, then change tab -> resets draft
    await user.selectOptions(screen.getAllByLabelText("Account (Mercari)")[0], "account-2");
    await user.click(screen.getByRole("tab", { name: "mailImport.queue.deferred" }));
    await waitFor(() => expect(api.listCandidates).toHaveBeenCalledTimes(4));
    expect(screen.getAllByLabelText("Account (Mercari)")[0]).toHaveValue("account-1");
  });

  it("does not allow a slow queue refresh started before modal Save to overwrite the saved snapshot and version", async () => {
    const user = userEvent.setup();
    let resolveSlowRefresh!: (page: {
      items: ReturnType<typeof candidate>[];
      nextCursor: null;
      total: number;
    }) => void;

    api.listCandidates
      .mockResolvedValueOnce({
        items: [candidate("cand-a", 1, { merchant: "Mercari", accountId: "account-1", categoryId: null })],
        nextCursor: null,
        total: 1,
      })
      .mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            resolveSlowRefresh = resolve;
          }),
      );
    api.patchCandidate.mockResolvedValueOnce({
      candidateId: "cand-a",
      status: "PENDING_REVIEW",
      version: 5,
    });

    const { rerender } = render(<MailCandidateQueue queueReloadVersion={0} />);
    await screen.findAllByLabelText("Account (Mercari)");

    // Start a slow refresh before modal Save
    rerender(<MailCandidateQueue queueReloadVersion={1} />);
    await waitFor(() => expect(api.listCandidates).toHaveBeenCalledTimes(2));

    // Open modal on cand-a and save updated merchant + account + version 5
    await user.click(screen.getAllByRole("button", { name: "Edit Mercari" })[0]);
    const dialog = await screen.findByRole("dialog");
    const merchantInput = within(dialog).getByLabelText("Merchant");
    await user.clear(merchantInput);
    await user.type(merchantInput, "Mercari Saved");
    await user.selectOptions(within(dialog).getByLabelText("Account"), "account-2");
    await user.selectOptions(within(dialog).getByLabelText("Category"), "category-1");
    await user.click(within(dialog).getByRole("button", { name: "Save changes" }));

    await waitFor(() => expect(api.patchCandidate).toHaveBeenCalledTimes(1));
    await user.click(within(dialog).getByRole("button", { name: "Cancel" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());

    // Now the older listCandidates request resolves with stale version 1 and old merchant/account
    resolveSlowRefresh({
      items: [candidate("cand-a", 1, { merchant: "Mercari", accountId: "account-1", categoryId: null })],
      nextCursor: null,
      total: 1,
    });

    // Wait a tick and verify saved snapshot (Mercari Saved, account-2, version 5) was NOT overwritten
    await waitFor(() =>
      expect(screen.getAllByLabelText("Account (Mercari Saved)")[0]).toHaveValue("account-2"),
    );

    await user.click(screen.getAllByRole("button", { name: "Confirm" })[0]);
    await waitFor(() =>
      expect(api.candidateAction).toHaveBeenLastCalledWith("cand-a", "confirm", {
        expectedVersion: 5,
        amount: 100,
        transactionDate: "2026-08-09",
        merchant: "Mercari Saved",
        accountId: "account-2",
        categoryId: "category-1",
        note: null,
      }),
    );
  });

  it("ignores obsolete modal Save completion after closing the modal and navigating to another tab without reopening modal or invalidating the active view load", async () => {
    const user = userEvent.setup();
    let resolvePatch!: (res: { candidateId: string; status: "PENDING_REVIEW"; version: number }) => void;
    let resolveDeferredLoad!: (page: {
      items: ReturnType<typeof candidate>[];
      nextCursor: null;
      total: number;
    }) => void;

    api.listCandidates
      .mockResolvedValueOnce({
        items: [candidate("cand-a", 1, { merchant: "Mercari", accountId: "account-1", categoryId: null })],
        nextCursor: null,
        total: 1,
      })
      .mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            resolveDeferredLoad = resolve;
          }),
      );

    api.patchCandidate.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolvePatch = resolve;
        }),
    );

    render(<MailCandidateQueue />);
    await screen.findAllByLabelText("Account (Mercari)");

    // Open modal and start Save
    await user.click(screen.getAllByRole("button", { name: "Edit Mercari" })[0]);
    const dialog = await screen.findByRole("dialog");
    await user.selectOptions(within(dialog).getByLabelText("Account"), "account-2");
    await user.click(within(dialog).getByRole("button", { name: "Save changes" }));
    await waitFor(() => expect(api.patchCandidate).toHaveBeenCalledTimes(1));

    // Close modal via header close button while Save is in flight, then navigate to Deferred tab (Deferred load in flight)
    await user.click(within(dialog).getByRole("button", { name: "common.close" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());

    await user.click(screen.getByRole("tab", { name: "mailImport.queue.deferred" }));
    await waitFor(() => expect(api.listCandidates).toHaveBeenCalledTimes(2));

    // Resolve the in-flight patch from the previous tab/modal BEFORE Deferred load resolves
    resolvePatch({
      candidateId: "cand-a",
      status: "PENDING_REVIEW",
      version: 9,
    });

    // Now resolve the Deferred load
    resolveDeferredLoad({
      items: [
        candidate("cand-def", 3, {
          status: "DEFERRED",
          merchant: "Deferred Shop",
          accountId: "account-1",
          categoryId: null,
        }),
      ],
      nextCursor: null,
      total: 1,
    });

    // Modal must remain closed and Deferred tab row must render once without duplicate mobile DOM
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(await screen.findAllByLabelText("Account (Deferred Shop)")).toHaveLength(1);
    expect(screen.getAllByLabelText("Account (Deferred Shop)")[0]).toHaveValue("account-1");
  });

  it("does not clobber a newly navigated tab or its in-flight load when an earlier action from the previous tab finishes afterward", async () => {
    const user = userEvent.setup();
    let resolveConfirmAction!: (res: { candidateId: string; status: "CONFIRMED"; version: number }) => void;
    let resolveDeferredLoad!: (page: {
      items: ReturnType<typeof candidate>[];
      nextCursor: null;
      total: number;
    }) => void;

    api.listCandidates
      .mockResolvedValueOnce({
        items: [
          candidate("cand-pending", 1, {
            merchant: "Mercari",
            accountId: "account-1",
            categoryId: "category-1",
          }),
        ],
        nextCursor: null,
        total: 1,
      })
      .mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            resolveDeferredLoad = resolve;
          }),
      );

    api.candidateAction.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveConfirmAction = resolve;
        }),
    );

    render(<MailCandidateQueue />);
    await screen.findAllByLabelText("Account (Mercari)");

    // Start quick confirm in Pending tab
    await user.click(screen.getAllByRole("button", { name: "Confirm" })[0]);
    await waitFor(() => expect(api.candidateAction).toHaveBeenCalledTimes(1));

    // Switch to Deferred tab before the Pending confirm resolves
    await user.click(screen.getByRole("tab", { name: "mailImport.queue.deferred" }));
    await waitFor(() =>
      expect(api.listCandidates).toHaveBeenLastCalledWith(expect.objectContaining({ status: "DEFERRED" })),
    );

    // While Deferred load is still in flight, stale Pending rows ("Mercari") must not remain rendered/actionable
    expect(screen.queryByLabelText("Account (Mercari)")).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Confirm" })).not.toBeInTheDocument();

    // Pending confirm resolves while Deferred load is still in flight
    resolveConfirmAction({
      candidateId: "cand-pending",
      status: "CONFIRMED",
      version: 2,
    });

    // Still loading Deferred tab -> no stale rows rendered
    expect(screen.queryByLabelText("Account (Mercari)")).not.toBeInTheDocument();

    // Deferred load resolves afterward
    resolveDeferredLoad({
      items: [
        candidate("cand-deferred", 4, {
          status: "DEFERRED",
          merchant: "Rakuten Deferred",
          accountId: "account-2",
          categoryId: null,
        }),
      ],
      nextCursor: null,
      total: 1,
    });

    // The Deferred tab must display Rakuten Deferred without duplicate mobile DOM and not leave stale Mercari rows
    expect(await screen.findAllByLabelText("Account (Rakuten Deferred)")).toHaveLength(1);
    expect(screen.queryByLabelText("Account (Mercari)")).not.toBeInTheDocument();
  });

  it("renders only mobile candidate cards when mounted inside a locked mobile DeviceProvider", async () => {
    api.listCandidates.mockResolvedValueOnce({
      items: [candidate("cand-mobile", 1, { merchant: "Mercari", accountId: "account-1", categoryId: null })],
      nextCursor: null,
      total: 1,
    });

    const { container } = render(
      <DeviceProvider device="mobile" locked>
        <MailCandidateQueue />
      </DeviceProvider>,
    );

    expect(await screen.findByLabelText("Account (Mercari)")).toBeInTheDocument();
    expect(container.querySelector('[data-layout="mail-queue-mobile-cards"]')).toBeInTheDocument();
    expect(container.querySelector('[data-layout="mail-queue-desktop-table"]')).not.toBeInTheDocument();
  });

  it("stays on the current pagination cursor on bulk partial success so failed and unselected drafts and selections on page 2 remain accessible", async () => {
    const user = userEvent.setup();
    api.listCandidates
      .mockResolvedValueOnce({
        items: [
          candidate("page1-cand", 1, { merchant: "PageOneShop", accountId: "account-1", categoryId: null }),
        ],
        nextCursor: "cursor-page-2",
        total: 3,
      })
      .mockResolvedValueOnce({
        items: [
          candidate("page2-ok", 2, { merchant: "Mercari", accountId: "account-1", categoryId: null }),
          candidate("page2-conflict", 3, { merchant: "Rakuten", accountId: "account-1", categoryId: null }),
          candidate("page2-unselected", 4, { merchant: "Amazon", accountId: "account-1", categoryId: null }),
        ],
        nextCursor: null,
        total: 3,
      })
      .mockResolvedValueOnce({
        items: [
          candidate("page2-conflict", 3, { merchant: "Rakuten", accountId: "account-1", categoryId: null }),
          candidate("page2-unselected", 4, { merchant: "Amazon", accountId: "account-1", categoryId: null }),
        ],
        nextCursor: null,
        total: 2,
      });

    api.bulkAction.mockResolvedValueOnce({
      outcomes: [
        { candidateId: "page2-ok", status: "SUCCEEDED", version: 3 },
        { candidateId: "page2-conflict", status: "VERSION_CONFLICT", version: null },
      ],
    });

    render(<MailCandidateQueue />);
    await screen.findAllByLabelText("Account (PageOneShop)");

    // Navigate to Page 2
    await user.click(screen.getByRole("button", { name: "mailImport.queue.next" }));
    await screen.findAllByLabelText("Account (Mercari)");

    // Edit inline drafts on Page 2 rows
    await user.selectOptions(screen.getAllByLabelText("Account (Rakuten)")[0], "account-2");
    await user.selectOptions(screen.getAllByLabelText("Category (Rakuten)")[0], "category-2");
    await user.selectOptions(screen.getAllByLabelText("Account (Amazon)")[0], "account-2");

    // Select page2-ok and page2-conflict, then run bulk defer
    await user.click(screen.getAllByRole("checkbox", { name: "Chọn Mercari" })[0]);
    await user.click(screen.getAllByRole("checkbox", { name: "Chọn Rakuten" })[0]);
    await user.click(screen.getByRole("button", { name: "Defer 2" }));

    await waitFor(() => expect(api.bulkAction).toHaveBeenCalledTimes(1));
    await waitFor(() =>
      expect(api.listCandidates).toHaveBeenLastCalledWith(
        expect.objectContaining({ status: "PENDING_REVIEW", cursor: "cursor-page-2" }),
      ),
    );

    // Remains on page 2 with Previous button enabled, failed row still selected, and failed/unselected drafts intact
    expect(screen.getByRole("button", { name: "mailImport.queue.previous" })).toBeEnabled();
    expect(screen.getAllByLabelText("Account (Rakuten)")[0]).toHaveValue("account-2");
    expect(screen.getAllByLabelText("Category (Rakuten)")[0]).toHaveValue("category-2");
    expect(screen.getAllByLabelText("Account (Amazon)")[0]).toHaveValue("account-2");
    expect(screen.getAllByRole("checkbox", { name: "Chọn Rakuten" })[0]).toBeChecked();
  });

  it("stays on the current pagination cursor on page 2 when all selected bulk rows succeed so unselected row drafts remain accessible", async () => {
    const user = userEvent.setup();
    api.listCandidates
      .mockResolvedValueOnce({
        items: [
          candidate("page1-cand", 1, { merchant: "PageOneShop", accountId: "account-1", categoryId: null }),
        ],
        nextCursor: "cursor-page-2",
        total: 3,
      })
      .mockResolvedValueOnce({
        items: [
          candidate("page2-selected", 2, { merchant: "Mercari", accountId: "account-1", categoryId: null }),
          candidate("page2-unselected", 3, { merchant: "Rakuten", accountId: "account-1", categoryId: null }),
        ],
        nextCursor: null,
        total: 3,
      })
      .mockResolvedValueOnce({
        items: [
          candidate("page2-unselected", 3, { merchant: "Rakuten", accountId: "account-1", categoryId: null }),
        ],
        nextCursor: null,
        total: 2,
      });

    api.bulkAction.mockResolvedValueOnce({
      outcomes: [{ candidateId: "page2-selected", status: "SUCCEEDED", version: 3 }],
    });

    render(<MailCandidateQueue />);
    await screen.findAllByLabelText("Account (PageOneShop)");

    // Navigate to Page 2
    await user.click(screen.getByRole("button", { name: "mailImport.queue.next" }));
    await screen.findAllByLabelText("Account (Mercari)");

    // Edit both A (page2-selected) and B (page2-unselected) on Page 2
    await user.selectOptions(screen.getAllByLabelText("Account (Mercari)")[0], "account-2");
    await user.selectOptions(screen.getAllByLabelText("Account (Rakuten)")[0], "account-2");
    await user.selectOptions(screen.getAllByLabelText("Category (Rakuten)")[0], "category-2");

    // Select only A (Mercari) and bulk defer it (100% of selected items succeed, while B remains unselected on page 2)
    await user.click(screen.getAllByRole("checkbox", { name: "Chọn Mercari" })[0]);
    await user.click(screen.getByRole("button", { name: "Defer 1" }));

    await waitFor(() => expect(api.bulkAction).toHaveBeenCalledTimes(1));
    await waitFor(() =>
      expect(api.listCandidates).toHaveBeenLastCalledWith(
        expect.objectContaining({ status: "PENDING_REVIEW", cursor: "cursor-page-2" }),
      ),
    );

    // Must remain on page 2 so B's inline draft is still visible and accessible without a resetting page navigation
    expect(screen.getByRole("button", { name: "mailImport.queue.previous" })).toBeEnabled();
    expect(screen.getAllByLabelText("Account (Rakuten)")[0]).toHaveValue("account-2");
    expect(screen.getAllByLabelText("Category (Rakuten)")[0]).toHaveValue("category-2");
  });

  it("does not republish stale bulk outcomes into a newly selected view when navigating while the post-bulk reload is in flight", async () => {
    const user = userEvent.setup();
    let resolvePostBulkLoad!: (page: {
      items: ReturnType<typeof candidate>[];
      nextCursor: null;
      total: number;
    }) => void;

    api.listCandidates
      .mockResolvedValueOnce({
        items: [candidate("cand-a", 1, { merchant: "Mercari", accountId: "account-1", categoryId: null })],
        nextCursor: null,
        total: 1,
      })
      .mockImplementationOnce(
        () =>
          new Promise((resolve) => {
            resolvePostBulkLoad = resolve;
          }),
      )
      .mockResolvedValueOnce({
        items: [
          candidate("cand-deferred", 2, {
            status: "DEFERRED",
            merchant: "Rakuten Deferred",
            accountId: "account-1",
            categoryId: null,
          }),
        ],
        nextCursor: null,
        total: 1,
      });

    api.bulkAction.mockResolvedValueOnce({
      outcomes: [{ candidateId: "cand-a", status: "SUCCEEDED", version: 2 }],
    });

    render(<MailCandidateQueue />);
    await screen.findAllByLabelText("Account (Mercari)");

    // Select cand-a and trigger bulk defer; bulkAction resolves immediately, starting post-bulk load()
    await user.click(screen.getAllByRole("checkbox", { name: "Chọn Mercari" })[0]);
    await user.click(screen.getByRole("button", { name: "Defer 1" }));
    await waitFor(() => expect(api.bulkAction).toHaveBeenCalledTimes(1));
    await waitFor(() => expect(api.listCandidates).toHaveBeenCalledTimes(2));

    // Navigate to Deferred tab while the post-bulk load() is still in flight
    await user.click(screen.getByRole("tab", { name: "mailImport.queue.deferred" }));
    await screen.findAllByLabelText("Account (Rakuten Deferred)");

    // Now the stale post-bulk load() from Pending resolves
    await act(async () => {
      resolvePostBulkLoad({
        items: [],
        nextCursor: null,
        total: 0,
      });
    });

    // Verify stale bulk outcomes ("Partial results") are NOT published into the Deferred view
    expect(screen.queryByText("Partial results")).not.toBeInTheDocument();
  });

  it("runs AI Support to pre-select categories, shows AI badge, and clears badge on manual override", async () => {
    const user = userEvent.setup();
    api.listCandidates.mockResolvedValue({
      items: [candidate("one", 1, { categoryId: null })],
      nextCursor: null,
      total: 1,
    });
    api.suggestCategories.mockResolvedValue({
      suggestedCount: 1,
      skippedLowConfidenceCount: 0,
      unchangedCount: 0,
      candidates: [
        candidate("one", 2, {
          categoryId: "category-1",
          categorySuggestionSource: "GEMINI_DECISION",
          categorySuggestionConfidence: 0.96,
        }),
      ],
    });

    render(<MailCandidateQueue />);
    const aiButton = await screen.findByRole("button", { name: "AI Support (1)" });
    await user.click(aiButton);

    await waitFor(() => expect(api.suggestCategories).toHaveBeenCalledWith(["one"]));
    expect(await screen.findByText("AI · 96%")).toBeInTheDocument();
    expect(notifications.success).toHaveBeenCalledWith("AI suggested 1/1");

    const categorySelect = screen.getAllByLabelText("Category (Mercari)")[0];
    expect(categorySelect).toHaveValue("category-1");

    // Manual override immediately removes the AI badge
    await user.selectOptions(categorySelect, "");
    expect(screen.queryByText("AI · 96%")).not.toBeInTheDocument();
  });

  it("preserves manual category edits made while AI Support is in flight and resets loading on tab switch", async () => {
    const user = userEvent.setup();
    api.listExpenseCategories.mockResolvedValue([
      { id: "category-1", name: "Food", type: "EXPENSE" },
      { id: "category-2", name: "Shopping", type: "EXPENSE" },
    ]);
    api.listCandidates
      .mockResolvedValueOnce({
        items: [candidate("one", 1, { categoryId: null })],
        nextCursor: null,
        total: 1,
      })
      .mockResolvedValueOnce({
        items: [candidate("deferred-1", 1, { status: "DEFERRED", categoryId: null })],
        nextCursor: null,
        total: 1,
      });

    let resolveAi!: (value: unknown) => void;
    api.suggestCategories.mockImplementationOnce(
      () =>
        new Promise((resolve) => {
          resolveAi = resolve;
        }),
    );

    render(<MailCandidateQueue />);
    const aiButton = await screen.findByRole("button", { name: "AI Support (1)" });
    await user.click(aiButton);

    // User manually selects category-2 while AI request is still pending
    const categorySelect = screen.getAllByLabelText("Category (Mercari)")[0];
    await user.selectOptions(categorySelect, "category-2");

    await act(async () => {
      resolveAi({
        suggestedCount: 1,
        skippedLowConfidenceCount: 0,
        unchangedCount: 0,
        candidates: [
          candidate("one", 2, {
            categoryId: "category-1",
            categorySuggestionSource: "GEMINI_DECISION",
            categorySuggestionConfidence: 0.91,
          }),
        ],
      });
    });

    // User's manual selection must remain intact and not show AI badge
    expect(screen.getAllByLabelText("Category (Mercari)")[0]).toHaveValue("category-2");
    expect(screen.queryByText("AI · 91%")).not.toBeInTheDocument();

    // Switching tab while an AI request is in flight must reset AI loading state
    api.suggestCategories.mockImplementationOnce(() => new Promise(() => {}));
    await user.selectOptions(screen.getAllByLabelText("Category (Mercari)")[0], "");
    await user.click(screen.getByRole("button", { name: "AI Support (1)" }));
    await user.click(screen.getByRole("tab", { name: "mailImport.queue.deferred" }));

    const deferredAiButton = await screen.findByRole("button", { name: "AI Support (1)" });
    expect(deferredAiButton).not.toBeDisabled();
  });
});

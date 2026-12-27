import React from "react";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { beforeEach, describe, expect, it, vi } from "vitest";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationProvider } from "../components/notification-provider";
import { QueryProvider } from "../components/query-provider";
import { getQueryClient } from "../lib/query-client";
import { AccountDeletionModal } from "../features/accounts/components/AccountDeletionModal";
import { ConvertedTransferBadge } from "../features/transactions/components/ConvertedTransferBadge";
import { TransactionDetailView } from "../features/transactions/components/TransactionDetailView";
import type { Account, AccountDeletionPreview } from "../features/accounts/model";
import type { Transaction } from "../features/transactions/model";

const sampleAccount: Account = {
  id: "acc-main-123",
  name: "Ví Chi Tiêu Chính",
  type: "cash",
  currency: "VND",
  currentBalance: 5000000,
  startingBalance: 1000000,
  color: "#3b82f6",
  icon: "wallet",
};

const samplePreview: AccountDeletionPreview = {
  accountId: "acc-main-123",
  accountName: "Ví Chi Tiêu Chính",
  currency: "VND",
  currentBalance: 5000000,
  activeTransactionsCount: 15,
  softDeletedTransactionsCount: 2,
  directTransactionsCount: 12,
  transfersCount: 3,
  bankImportRulesCount: 1,
  csvImportSessionsCount: 0,
  previewRevision: "sha256-rev-test-token-12345",
  eligiblePolicies: ["PRESERVE_COUNTERPART", "DELETE_RELATED"],
  blockers: [],
  affectedWallets: [
    {
      counterpartAccountId: "acc-savings-456",
      counterpartAccountName: "Sổ Tiết Kiệm",
      currency: "VND",
      currentBalance: 20000000,
      outgoingTransfersCount: 1,
      incomingTransfersCount: 2,
      preserveCounterpartSimulatedBalance: 20000000,
      deleteRelatedSimulatedBalance: 18500000,
      isArchived: false,
    },
  ],
};

function renderWithProviders(ui: React.ReactElement) {
  return render(
    <QueryProvider>
      <I18nProvider>
        <NotificationProvider>{ui}</NotificationProvider>
      </I18nProvider>
    </QueryProvider>,
  );
}

describe("Account Safe Deletion & Transfer Preservation", () => {
  beforeEach(() => {
    localStorage.setItem("lang", "vi");
    const qc = getQueryClient();
    qc.clear();
    qc.setDefaultOptions({ queries: { retry: false } });
    vi.restoreAllMocks();
  });

  describe("AccountDeletionModal Wizard", () => {
    it("stops polling the backup job when the deletion dialog unmounts", async () => {
      const fetchMock = vi.fn(async (input: RequestInfo | URL) => {
        const data = String(input).endsWith("/deletion-preview") ? samplePreview : { jobId: "test-job" };
        return Response.json(data);
      });
      vi.stubGlobal("fetch", fetchMock);
      const { unmount } = renderWithProviders(
        <AccountDeletionModal
          account={sampleAccount}
          onClose={vi.fn()}
          onArchive={vi.fn()}
          onDeleted={vi.fn()}
        />,
      );
      const download = await screen.findByRole("button", { name: /Tải bản sao lưu/i });
      vi.useFakeTimers({ toFake: ["setInterval", "clearInterval"] });
      try {
        fireEvent.click(download);
        await waitFor(() => expect(vi.getTimerCount()).toBeGreaterThan(0));
        await vi.advanceTimersByTimeAsync(1500);
        expect(fetchMock).toHaveBeenCalledWith("/api/bff/export/jobs/test-job", expect.anything());
        unmount();
        const requests = fetchMock.mock.calls.length;
        await vi.advanceTimersByTimeAsync(3000);
        expect(fetchMock).toHaveBeenCalledTimes(requests);
      } finally {
        vi.useRealTimers();
      }
    });

    it("cannot acknowledge a backup that has never been downloaded", async () => {
      vi.stubGlobal("fetch", vi.fn().mockResolvedValue(new Response(JSON.stringify(samplePreview))));
      renderWithProviders(
        <AccountDeletionModal
          account={sampleAccount}
          onClose={vi.fn()}
          onArchive={vi.fn()}
          onDeleted={vi.fn()}
        />,
      );
      await screen.findByText("Sổ Tiết Kiệm");
      const checkboxes = screen.getAllByRole("checkbox");
      expect(checkboxes[0]).toBeDisabled();
      fireEvent.change(screen.getByPlaceholderText(/Nhập chính xác tên ví/i), {
        target: { value: sampleAccount.name },
      });
      expect(screen.getByRole("button", { name: /Xoá ví vĩnh viễn/i })).toBeDisabled();
    });

    it("recovers a committed deletion when the response is lost", async () => {
      let submitted: any;
      const onDeleted = vi.fn();
      vi.stubGlobal(
        "fetch",
        vi.fn(async (input: RequestInfo | URL, init?: RequestInit) => {
          const url = String(input);
          if (url.endsWith("/deletion-preview")) return new Response(JSON.stringify(samplePreview));
          if (url.endsWith("/delete")) {
            submitted = JSON.parse(String(init?.body));
            throw new TypeError("Network response lost");
          }
          if (url.includes("/deletion-operations/")) {
            expect(url).toContain(submitted.operationId);
            return new Response(
              JSON.stringify({
                operationId: submitted.operationId,
                accountId: sampleAccount.id,
                completedAt: new Date().toISOString(),
              }),
            );
          }
          return new Response("{}", { status: 404 });
        }),
      );
      renderWithProviders(
        <AccountDeletionModal
          account={sampleAccount}
          onClose={vi.fn()}
          onArchive={vi.fn()}
          onDeleted={onDeleted}
        />,
      );
      await screen.findByText("Sổ Tiết Kiệm");
      fireEvent.click(screen.getByLabelText(/Tiếp tục mà không sao lưu/i));
      fireEvent.change(screen.getByPlaceholderText(/Nhập chính xác tên ví/i), {
        target: { value: sampleAccount.name },
      });
      fireEvent.click(screen.getByRole("button", { name: /Xoá ví vĩnh viễn/i }));
      await waitFor(() => expect(onDeleted).toHaveBeenCalledWith(sampleAccount));
    });

    it("renders preview with advisory banner, affected wallets, and requires name confirmation", async () => {
      vi.stubGlobal(
        "fetch",
        vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
          const url = String(input);
          if (url.includes("/api/bff/accounts/acc-main-123/deletion-preview")) {
            return new Response(JSON.stringify(samplePreview), { status: 200 });
          }
          return new Response(JSON.stringify({}), { status: 200 });
        }),
      );

      const onArchive = vi.fn();
      const onDeleted = vi.fn();
      const onClose = vi.fn();

      renderWithProviders(
        <AccountDeletionModal
          account={sampleAccount}
          onClose={onClose}
          onArchive={onArchive}
          onDeleted={onDeleted}
        />,
      );

      // Advisory banner recommending archive
      await screen.findByText(/Khuyên dùng: Lưu trữ ví thay vì xoá vĩnh viễn/i);
      const archiveBtn = screen.getByRole("button", { name: /Lưu trữ ví này/i });
      expect(archiveBtn).toBeInTheDocument();

      // Verify affected wallets simulation table
      expect(screen.getByText("Sổ Tiết Kiệm")).toBeInTheDocument();
      expect(screen.getByText("12")).toBeInTheDocument(); // direct transactions count
      expect(screen.getByText("2")).toBeInTheDocument(); // soft deleted transactions count

      // Verify delete button is disabled initially
      const deleteBtn = screen.getByRole("button", { name: /Xoá ví vĩnh viễn/i });
      expect(deleteBtn).toBeDisabled();

      // Check "Tiếp tục mà không sao lưu"
      const skipBackupCheckbox = screen.getByLabelText(/Tiếp tục mà không sao lưu/i);
      fireEvent.click(skipBackupCheckbox);

      // Still disabled because name does not match
      expect(deleteBtn).toBeDisabled();

      // Enter mismatched name
      const nameInput = screen.getByPlaceholderText(/Nhập chính xác tên ví/i);
      fireEvent.change(nameInput, { target: { value: "Sai tên ví" } });
      expect(deleteBtn).toBeDisabled();

      // Enter matching name
      fireEvent.change(nameInput, { target: { value: "Ví Chi Tiêu Chính" } });
      expect(deleteBtn).toBeEnabled();
    });

    it("clicking archive from advisory calls onArchive and closes modal", async () => {
      vi.stubGlobal(
        "fetch",
        vi.fn().mockImplementation(async (input: RequestInfo | URL) => {
          const url = String(input);
          if (url.includes("/api/bff/accounts/acc-main-123/deletion-preview")) {
            return new Response(JSON.stringify(samplePreview), { status: 200 });
          }
          return new Response(JSON.stringify({}), { status: 200 });
        }),
      );

      const onArchive = vi.fn();
      const onDeleted = vi.fn();
      const onClose = vi.fn();

      renderWithProviders(
        <AccountDeletionModal
          account={sampleAccount}
          onClose={onClose}
          onArchive={onArchive}
          onDeleted={onDeleted}
        />,
      );

      await screen.findByText(/Khuyên dùng: Lưu trữ ví thay vì xoá vĩnh viễn/i);
      const archiveBtn = screen.getByRole("button", { name: /Lưu trữ ví này/i });
      fireEvent.click(archiveBtn);

      expect(onArchive).toHaveBeenCalledWith(sampleAccount);
      expect(onClose).toHaveBeenCalled();
    });

    it("submits delete mutation with chosen policy and revision token", async () => {
      let deleteRequestBody: any = null;

      vi.stubGlobal(
        "fetch",
        vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
          const url = String(input);
          const method = init?.method || "GET";

          if (url.includes("/api/bff/accounts/acc-main-123/deletion-preview")) {
            return new Response(JSON.stringify(samplePreview), { status: 200 });
          }

          if (url.includes("/api/bff/accounts/acc-main-123/delete") && method === "POST") {
            deleteRequestBody = JSON.parse(String(init?.body || "{}"));
            return new Response(
              JSON.stringify({
                operationId: "op-test-uuid-999",
                accountId: "acc-main-123",
                transferPolicy: deleteRequestBody.transferPolicy,
                convertedTransfersCount: 3,
                deletedTransfersCount: 0,
                purgedTransactionsCount: 14,
                affectedCounterpartAccountIds: ["acc-savings-456"],
                completedAt: new Date().toISOString(),
              }),
              { status: 200 },
            );
          }

          return new Response(JSON.stringify({}), { status: 200 });
        }),
      );

      const onArchive = vi.fn();
      const onDeleted = vi.fn();
      const onClose = vi.fn();

      renderWithProviders(
        <AccountDeletionModal
          account={sampleAccount}
          onClose={onClose}
          onArchive={onArchive}
          onDeleted={onDeleted}
        />,
      );

      await screen.findByText(/Khuyên dùng: Lưu trữ ví thay vì xoá vĩnh viễn/i);

      // Select DELETE_RELATED policy radio
      const deleteRelatedRadio = screen.getByLabelText(/Xoá toàn bộ giao dịch chuyển tiền liên quan/i);
      fireEvent.click(deleteRelatedRadio);

      // Acknowledge skipped backup
      const skipBackupCheckbox = screen.getByLabelText(/Tiếp tục mà không sao lưu/i);
      fireEvent.click(skipBackupCheckbox);

      // Enter account name
      const nameInput = screen.getByPlaceholderText(/Nhập chính xác tên ví/i);
      fireEvent.change(nameInput, { target: { value: "Ví Chi Tiêu Chính" } });

      const deleteBtn = screen.getByRole("button", { name: /Xoá ví vĩnh viễn/i });
      expect(deleteBtn).toBeEnabled();
      fireEvent.click(deleteBtn);

      await waitFor(() => {
        expect(deleteRequestBody).toEqual(
          expect.objectContaining({
            previewRevision: "sha256-rev-test-token-12345",
            transferPolicy: "DELETE_RELATED",
            confirmationAccountName: "Ví Chi Tiêu Chính",
            backupSkipped: true,
          }),
        );
      });

      expect(onDeleted).toHaveBeenCalledWith(sampleAccount);
      expect(onClose).toHaveBeenCalled();
    });

    it("displays 409 conflict error and allows refreshing preview", async () => {
      let previewCallCount = 0;

      vi.stubGlobal(
        "fetch",
        vi.fn().mockImplementation(async (input: RequestInfo | URL, init?: RequestInit) => {
          const url = String(input);
          const method = init?.method || "GET";

          if (url.includes("/api/bff/accounts/acc-main-123/deletion-preview")) {
            previewCallCount++;
            return new Response(JSON.stringify(samplePreview), { status: 200 });
          }

          if (url.includes("/api/bff/accounts/acc-main-123/delete") && method === "POST") {
            return new Response(
              JSON.stringify({
                error: {
                  code: "ACCOUNT_DELETION_REVISION_MISMATCH",
                  message: "Revision token outdated. Ledger changed.",
                },
              }),
              { status: 409 },
            );
          }

          return new Response(JSON.stringify({}), { status: 200 });
        }),
      );

      renderWithProviders(
        <AccountDeletionModal
          account={sampleAccount}
          onClose={vi.fn()}
          onArchive={vi.fn()}
          onDeleted={vi.fn()}
        />,
      );

      await screen.findByText(/Khuyên dùng: Lưu trữ ví thay vì xoá vĩnh viễn/i);

      fireEvent.click(screen.getByLabelText(/Tiếp tục mà không sao lưu/i));
      fireEvent.change(screen.getByPlaceholderText(/Nhập chính xác tên ví/i), {
        target: { value: "Ví Chi Tiêu Chính" },
      });

      fireEvent.click(screen.getByRole("button", { name: /Xoá ví vĩnh viễn/i }));

      // Conflict error banner should appear
      await screen.findByText(/Dữ liệu ví hoặc các giao dịch liên quan đã thay đổi/i);
      const refreshBtn = screen.getByRole("button", { name: /Làm mới xem trước/i });
      expect(refreshBtn).toBeInTheDocument();

      const initialCount = previewCallCount;
      fireEvent.click(refreshBtn);

      await waitFor(() => {
        expect(previewCallCount).toBeGreaterThan(initialCount);
      });
    });
  });

  describe("Converted Transfer Badge & Read-only Display", () => {
    it("renders ConvertedTransferBadge only for converted transfer records", () => {
      const { rerender } = renderWithProviders(
        <ConvertedTransferBadge
          originKind="account_deletion_transfer"
          originTransferDirection="in"
          originAccountName="Ví Đã Xoá"
        />,
      );

      expect(screen.getByTestId("converted-transfer-badge")).toBeInTheDocument();
      expect(screen.getByText("Chuyển tiền từ ví đã xoá")).toBeInTheDocument();

      // Regular transaction renders null
      rerender(
        <QueryProvider>
          <I18nProvider>
            <ConvertedTransferBadge
              originKind="regular"
              originTransferDirection={null}
              originAccountName={null}
            />
          </I18nProvider>
        </QueryProvider>,
      );

      expect(screen.queryByTestId("converted-transfer-badge")).not.toBeInTheDocument();
    });

    it("displays converted transfer provenance and disables editing in TransactionDetailView", () => {
      const convertedTxn: Transaction = {
        transactionId: "tx-conv-100",
        type: "income",
        amount: 500000,
        currency: "VND",
        txnDate: "2026-08-15",
        accountId: "acc-savings-456",
        note: "Tiền trả lại",
        originKind: "account_deletion_transfer",
        originAccountId: "acc-main-123",
        originAccountName: "Ví Cũ",
        originTransferDirection: "in",
        originConvertedAt: "2026-09-05T12:00:00Z",
      };

      const onEdit = vi.fn();
      const onDelete = vi.fn();

      renderWithProviders(
        <TransactionDetailView
          transaction={convertedTxn}
          accountName={(id) => (id === "acc-savings-456" ? "Sổ Tiết Kiệm" : "Ví Cũ")}
          onEdit={onEdit}
          onDelete={onDelete}
        />,
      );

      // Verify origin section
      expect(screen.getByText("Nguồn gốc")).toBeInTheDocument();
      expect(screen.getByText(/Chuyển từ ví «Ví Cũ» \(đã xoá\)/i)).toBeInTheDocument();
      expect(screen.getByText(/Khoản tiền này không tính vào thống kê thu\/chi/i)).toBeInTheDocument();

      // Verify Edit button is not rendered, but read-only notice is displayed
      expect(screen.queryByRole("button", { name: /^Sửa$/i })).not.toBeInTheDocument();
      expect(screen.getByText("Giao dịch chuyển đổi từ ví đã xoá không thể chỉnh sửa.")).toBeInTheDocument();

      // Delete button remains available
      expect(screen.getByRole("button", { name: /Xóa/i })).toBeInTheDocument();
    });
  });
});

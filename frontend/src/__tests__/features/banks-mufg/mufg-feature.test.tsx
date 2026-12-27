import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor, within } from "@testing-library/react";

vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: any) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

vi.mock("../../../components/i18n-provider", async (importOriginal) => {
  const { translate } = await importOriginal<typeof import("../../../components/i18n-provider")>();
  const t = (key: string) => (key.startsWith("mufgRules.") ? translate("ja", key) : key);
  return {
    useI18n: () => ({
      t,
      lang: "ja",
    }),
  };
});

const { bffRequest } = vi.hoisted(() => ({ bffRequest: vi.fn() }));
vi.mock("../../../lib/bff-request", () => ({ bffRequest }));

import { MufgHubScreen, MufgImportScreen, MufgRulesScreen } from "../../../features/banks-mufg";
import { TransactionDetailView } from "../../../features/transactions/components/TransactionDetailView";
import type { Transaction } from "../../../features/transactions/model";

describe("MUFG Bank Import Feature", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  describe("MufgHubScreen", () => {
    it("shows CSV import availability without implying a live bank connection", async () => {
      bffRequest.mockResolvedValueOnce({
        eligibleAccounts: [
          {
            id: "acc-1",
            name: "三菱UFJ普通",
            currency: "JPY",
            type: "BANK",
            active: true,
            currentBalance: 100000,
          },
        ],
        availableRules: [],
        availableTemplates: [
          {
            key: "salary",
            name: "給与振込",
            description: "給与受取時の自動分類",
            actionKind: "category",
          },
        ],
        ready: true,
      });

      render(<MufgHubScreen />);

      await waitFor(() => {
        expect(screen.getByText("登録済みのMUFG口座")).toBeInTheDocument();
      });
      expect(screen.queryByText("銀行との自動同期は行いません。")).not.toBeInTheDocument();
      expect(screen.queryByText("連携中")).not.toBeInTheDocument();
      expect(screen.getByText(/三菱UFJ普通/)).toBeInTheDocument();
      expect(screen.getAllByText(/100,000/).length).toBeGreaterThanOrEqual(1);
      expect(screen.getByRole("link", { name: /明細を取り込む/ })).toHaveAttribute(
        "href",
        "/banks/mufg/import?accountId=acc-1",
      );
      expect(screen.getByRole("link", { name: /取引履歴/ })).toHaveAttribute(
        "href",
        "/transactions?accountId=acc-1",
      );
    });

    it("renders empty state and opens in-place dialog to create account with provider preset", async () => {
      bffRequest.mockResolvedValueOnce({
        eligibleAccounts: [],
        availableRules: [],
        availableTemplates: [],
        ready: false,
      });

      render(<MufgHubScreen />);

      await waitFor(() => {
        expect(screen.getByText(/銀行口座の登録が必要です/)).toBeInTheDocument();
      });

      const cta = screen.getByRole("button", { name: /MUFG口座を作成/ });
      expect(cta).toBeInTheDocument();

      // Open in-place dialog
      fireEvent.click(cta);

      await waitFor(() => {
        expect(screen.getByText("銀行口座を連携・追加")).toBeInTheDocument();
        expect(screen.getByDisplayValue("三菱UFJ銀行 普通預金")).toBeInTheDocument();
      });

      // Mock createAccount response and subsequent setup refresh
      bffRequest.mockResolvedValueOnce({
        id: "acc-new",
        name: "三菱UFJ銀行 普通預金",
        type: "bank",
        currency: "JPY",
        providerCode: 101,
      });
      bffRequest.mockResolvedValueOnce({
        eligibleAccounts: [
          {
            id: "acc-new",
            name: "三菱UFJ銀行 普通預金",
            currency: "JPY",
            type: "BANK",
            active: true,
            currentBalance: 0,
          },
        ],
        availableRules: [],
        availableTemplates: [],
        ready: true,
      });

      const submitBtn = screen.getByRole("button", { name: "口座を登録" });
      fireEvent.click(submitBtn);

      await waitFor(() => {
        expect(bffRequest).toHaveBeenCalledWith(
          "/accounts",
          expect.objectContaining({
            method: "POST",
            json: expect.objectContaining({
              name: "三菱UFJ銀行 普通預金",
              type: "bank",
              currency: "JPY",
              providerCode: 101,
            }),
          }),
        );
      });
    });
  });

  describe("MufgImportScreen", () => {
    it("renders empty state with CTA when no eligible accounts exist", async () => {
      bffRequest.mockResolvedValueOnce({
        eligibleAccounts: [],
        availableRules: [],
        availableTemplates: [],
        ready: false,
      });

      render(<MufgImportScreen />);

      await waitFor(() => {
        expect(screen.getByText(/MUFG 口座が未登録です/)).toBeInTheDocument();
        const cta = screen.getByRole("link", { name: "MUFG口座を作成" });
        expect(cta).toHaveAttribute(
          "href",
          "/accounts?create=1&providerCode=101&type=bank&currency=JPY&name=三菱UFJ銀行",
        );
      });
    });

    it("shows a setup failure instead of asking the user to create another account", async () => {
      bffRequest.mockRejectedValueOnce(new Error("NETWORK_ERROR"));
      render(<MufgImportScreen />);
      expect(await screen.findByRole("alert")).toHaveTextContent("口座情報を読み込めませんでした");
      expect(screen.queryByText("MUFG 口座が未登録です")).not.toBeInTheDocument();
    });

    it("allows uploading CSV and viewing preview with duplicates and rule chips", async () => {
      bffRequest.mockResolvedValueOnce({
        eligibleAccounts: [
          {
            id: "acc-1",
            name: "三菱UFJ普通",
            currency: "JPY",
            type: "BANK",
            active: true,
            currentBalance: 100000,
          },
        ],
        availableRules: [],
        availableTemplates: [],
        ready: true,
      });

      render(<MufgImportScreen />);

      await waitFor(() => {
        expect(screen.getByText(/1. CSVファイルの選択/)).toBeInTheDocument();
        expect(screen.queryByText(/厳格モード/)).not.toBeInTheDocument();
        expect(screen.queryByText(/柔軟モード/)).not.toBeInTheDocument();
      });

      // Mock preview response
      bffRequest.mockResolvedValueOnce({
        previewId: "prev-1",
        previewToken: "tok-123",
        accountId: "acc-1",
        sourceMode: "STRICT",
        totalRows: 2,
        newRowsCount: 1,
        duplicateRowsCount: 1,
        items: [
          {
            rowId: "row-1",
            sourceRowHash: "hash-1",
            sourceMode: "STRICT",
            bankFields: {
              txnDate: "2026-07-02",
              summary: "デビット１",
              details: "スイカ",
              amount: 1000,
              direction: "振替支払い",
              runningBalance: 99000,
            },
            proposal: {
              type: "transfer",
              targetAccountId: "acc-suica",
            },
            matchedRules: ["Suicaチャージ"],
            duplicateStatus: "NEW",
            warnings: [],
          },
          {
            rowId: "row-2",
            sourceRowHash: "hash-2",
            sourceMode: "STRICT",
            bankFields: {
              txnDate: "2026-07-01",
              summary: "利息",
              amount: 5,
              direction: "入金",
              runningBalance: 100000,
            },
            proposal: {
              type: "income",
            },
            matchedRules: [],
            duplicateStatus: "COMMITTED",
            warnings: [],
          },
        ],
        fileWarnings: [],
      });

      const fileInput = document.getElementById("csv-upload") as HTMLInputElement;
      expect(screen.getByRole("button", { name: /ファイルを選択/ })).toBeInTheDocument();
      const file = new File(["dummy content"], "mufg_202607.csv", { type: "text/csv" });
      fireEvent.change(fileInput, { target: { files: [file] } });
      expect(screen.getByText(/mufg_202607.csv/)).toBeInTheDocument();
      expect(screen.getByLabelText("ファイルをクリア")).toBeInTheDocument();

      const parseButton = screen.getByText("CSVを解析してプレビュー");
      fireEvent.click(parseButton);

      await waitFor(() => {
        expect(screen.getByText("スイカ")).toBeInTheDocument();
        expect(screen.getByText("Suicaチャージ")).toBeInTheDocument();
        expect(screen.getByText("新規")).toBeInTheDocument();
        expect(screen.getByText("重複")).toBeInTheDocument();
      });
      fireEvent.click(screen.getByRole("button", { name: "ファイル・口座を変更" }));
      expect(screen.getByText("mufg_202607.csv")).toBeInTheDocument();
      expect(screen.getByRole("button", { name: "CSVを解析してプレビュー" })).toBeEnabled();
      expect(screen.queryByText("Suicaチャージ")).not.toBeInTheDocument();
    });

    it("allows editing preview fields without selecting a source mode", async () => {
      bffRequest.mockResolvedValueOnce({
        eligibleAccounts: [
          {
            id: "acc-1",
            name: "三菱UFJ普通",
            currency: "JPY",
            type: "BANK",
            active: true,
            currentBalance: 100000,
          },
        ],
        availableRules: [],
        availableTemplates: [],
        ready: true,
      });

      render(<MufgImportScreen />);

      await waitFor(() => {
        expect(screen.getByText(/1. CSVファイルの選択/)).toBeInTheDocument();
      });

      // Mock preview response
      bffRequest.mockResolvedValueOnce({
        previewId: "prev-flex",
        previewToken: "tok-flex-123",
        accountId: "acc-1",
        sourceMode: "STRICT",
        totalRows: 1,
        newRowsCount: 1,
        duplicateRowsCount: 0,
        items: [
          {
            rowId: "row-1",
            sourceRowHash: "hash-flex-1",
            sourceMode: "STRICT",
            bankFields: {
              txnDate: "2026-07-02",
              summary: "デビット１",
              details: "スイカ",
              counterpartyName: "スイカ",
              amount: 1000,
              direction: "振替支払い",
              runningBalance: 99000,
            },
            proposal: {
              type: "expense",
              categoryId: "cat-1",
            },
            matchedRules: [],
            duplicateStatus: "NEW",
            warnings: [],
          },
        ],
        fileWarnings: [],
      });

      const fileInput = document.getElementById("csv-upload") as HTMLInputElement;
      const file = new File(["dummy content"], "mufg_202607.csv", { type: "text/csv" });
      fireEvent.change(fileInput, { target: { files: [file] } });

      const parseButton = screen.getByText("CSVを解析してプレビュー");
      fireEvent.click(parseButton);

      await waitFor(() => {
        expect(screen.getByDisplayValue("2026-07-02")).toBeInTheDocument();
        expect(screen.getByDisplayValue("1000")).toBeInTheDocument();
        expect(screen.getByDisplayValue("スイカ")).toBeInTheDocument();
      });

      // Edit date, amount, and counterparty inputs
      const dateInput = screen.getByDisplayValue("2026-07-02");
      fireEvent.change(dateInput, { target: { value: "2026-07-05" } });

      const amountInput = screen.getByDisplayValue("1000");
      fireEvent.change(amountInput, { target: { value: "1500" } });

      const counterpartyInput = screen.getByDisplayValue("スイカ");
      fireEvent.change(counterpartyInput, { target: { value: "モバイルSuica" } });

      // Mock commit response
      bffRequest.mockResolvedValueOnce({
        committedCount: 1,
        skippedDuplicateCount: 0,
        sourceRecoveryPending: false,
        transactionIds: ["tx-1"],
      });

      const commitBtn = screen.getByText("1 件を取り込む");
      fireEvent.click(commitBtn);

      await waitFor(() => {
        expect(bffRequest).toHaveBeenCalledWith(
          "/banks/mufg/imports/commit",
          expect.objectContaining({
            method: "POST",
            json: expect.objectContaining({
              previewToken: "tok-flex-123",
              accountId: "acc-1",
              sourceMode: "STRICT",
              items: [
                expect.objectContaining({
                  rowId: "row-1",
                  sourceRowHash: "hash-flex-1",
                  bankFields: expect.objectContaining({
                    txnDate: "2026-07-05",
                    amount: 1500,
                    counterpartyName: "モバイルSuica",
                  }),
                }),
              ],
            }),
          }),
        );
        expect(screen.getByText("インポートが完了しました")).toBeInTheDocument();
      });
    });

    it("allows rejecting an automatic transfer proposal and commits the row as an expense", async () => {
      bffRequest.mockResolvedValueOnce({
        eligibleAccounts: [{ id: "acc-1", name: "三菱UFJ普通", currency: "JPY", type: "BANK", active: true }],
        availableRules: [],
        availableTemplates: [],
        ready: true,
      });
      render(<MufgImportScreen />);
      await waitFor(() => expect(screen.getByText(/1. CSVファイルの選択/)).toBeInTheDocument());

      bffRequest.mockResolvedValueOnce({
        previewId: "prev-transfer",
        previewToken: "tok-transfer",
        accountId: "acc-1",
        sourceMode: "STRICT",
        totalRows: 1,
        newRowsCount: 1,
        duplicateRowsCount: 0,
        items: [
          {
            rowId: "row-transfer",
            sourceRowHash: "hash-transfer",
            sourceMode: "STRICT",
            bankFields: {
              txnDate: "2026-07-02",
              summary: "モバイルSuica",
              amount: 1000,
              direction: "支払い",
            },
            proposal: { type: "transfer", targetAccountId: "acc-suica" },
            matchedRules: ["Suicaチャージ"],
            duplicateStatus: "NEW",
            warnings: [],
          },
        ],
        fileWarnings: [],
      });
      fireEvent.change(document.getElementById("csv-upload") as HTMLInputElement, {
        target: { files: [new File(["dummy"], "mufg.csv", { type: "text/csv" })] },
      });
      fireEvent.click(screen.getByText("CSVを解析してプレビュー"));

      const toggle = await screen.findByRole("button", {
        name: "振替提案を切り替え row-transfer",
      });
      fireEvent.click(toggle);
      expect(screen.getByText("振替に戻す")).toBeInTheDocument();

      bffRequest.mockResolvedValueOnce({
        committedCount: 1,
        skippedDuplicateCount: 0,
        sourceRecoveryPending: false,
        transactionIds: ["tx-1"],
      });
      fireEvent.click(screen.getByText("1 件を取り込む"));

      await waitFor(() =>
        expect(bffRequest).toHaveBeenCalledWith(
          "/banks/mufg/imports/commit",
          expect.objectContaining({
            method: "POST",
            json: expect.objectContaining({
              items: [
                expect.objectContaining({
                  rowId: "row-transfer",
                  type: "expense",
                  targetAccountId: null,
                }),
              ],
            }),
          }),
        ),
      );
    });

    it("renders a mobile card review layout", async () => {
      Object.defineProperty(window, "matchMedia", {
        configurable: true,
        value: vi.fn().mockImplementation((query: string) => ({
          matches: query === "(max-width: 767px)",
          media: query,
          onchange: null,
          addEventListener: vi.fn(),
          removeEventListener: vi.fn(),
          addListener: vi.fn(),
          removeListener: vi.fn(),
          dispatchEvent: vi.fn(),
        })),
      });
      bffRequest.mockResolvedValueOnce({
        eligibleAccounts: [{ id: "acc-1", name: "三菱UFJ普通", currency: "JPY", type: "BANK", active: true }],
        availableRules: [],
        availableTemplates: [],
        ready: true,
      });

      render(<MufgImportScreen />);
      await waitFor(() => expect(screen.getByText(/1. CSVファイルの選択/)).toBeInTheDocument());

      bffRequest.mockResolvedValueOnce({
        previewId: "prev-mobile",
        previewToken: "tok-mobile",
        accountId: "acc-1",
        sourceMode: "STRICT",
        totalRows: 1,
        newRowsCount: 1,
        duplicateRowsCount: 0,
        items: [
          {
            rowId: "row-mobile",
            sourceRowHash: "hash-mobile",
            sourceMode: "STRICT",
            bankFields: {
              txnDate: "2026-07-02",
              summary: "デビット１",
              details: "コンビニ",
              amount: 1000,
              direction: "支払い",
              runningBalance: 99000,
            },
            proposal: { type: "transfer", targetAccountId: "acc-suica" },
            matchedRules: [],
            duplicateStatus: "NEW",
            warnings: [],
          },
        ],
        fileWarnings: [],
      });
      fireEvent.change(document.getElementById("csv-upload") as HTMLInputElement, {
        target: { files: [new File(["dummy"], "mufg.csv", { type: "text/csv" })] },
      });
      fireEvent.click(screen.getByText("CSVを解析してプレビュー"));

      await waitFor(() => {
        expect(screen.getByTestId("mufg-import-mobile-cards")).toBeInTheDocument();
        expect(screen.getByText("コンビニ")).toBeInTheDocument();
        expect(screen.getByRole("button", { name: "振替提案を切り替え row-mobile" })).toBeInTheDocument();
      });
    });
  });

  describe("MufgRulesScreen", () => {
    it("keeps the draft and shows a failed save inside the rule dialog", async () => {
      bffRequest
        .mockResolvedValueOnce([])
        .mockResolvedValueOnce([{ id: "cat", name: "食費", type: "expense" }])
        .mockResolvedValueOnce([])
        .mockRejectedValueOnce(new Error("Save failed"));
      render(<MufgRulesScreen />);
      const open = screen.getByRole("button", { name: "ルールを追加" });
      await waitFor(() => expect(open).toBeEnabled());
      fireEvent.click(open);
      const dialog = within(screen.getByRole("dialog"));
      const name = dialog.getByLabelText("ルール名");
      fireEvent.change(name, { target: { value: "Lunch" } });
      fireEvent.change(dialog.getByLabelText("マッチ文字列"), { target: { value: "Cafe" } });
      await dialog.findByRole("option", { name: /食費/ });
      fireEvent.click(dialog.getByText("作成する"));
      expect(await dialog.findByRole("alert")).toHaveTextContent("Save failed");
      expect(name).toHaveValue("Lunch");
    });

    it("lists rules and handles rule creation with required category and transfer target selectors", async () => {
      bffRequest
        .mockResolvedValueOnce([
          {
            id: "rule-1",
            name: "Suica振替",
            enabled: true,
            priority: 10,
            condition: { field: "details", operator: "contains", value: "スイカ" },
            actionKind: "transfer_target",
            suggestedTargetAccountId: "acc-suica",
          },
        ])
        .mockResolvedValueOnce([
          { id: "cat-salary", name: "給与", type: "INCOME" },
          { id: "cat-food", name: "食費", type: "EXPENSE" },
        ])
        .mockResolvedValueOnce([
          { id: "acc-mufg", name: "MUFG普通", currency: "JPY", type: "bank", providerCode: 101 },
          { id: "acc-suica", name: "Suicaカード", currency: "JPY", type: "ewallet", providerCode: 201 },
          { id: "acc-paypay", name: "PayPay", currency: "JPY", type: "ewallet", providerCode: 202 },
          { id: "acc-usd", name: "USD wallet", currency: "USD", type: "cash" },
        ]);

      render(<MufgRulesScreen />);

      await waitFor(() => {
        expect(screen.getByText("明細取込時に適用される分類・振替ルールを設定します")).toBeInTheDocument();
        expect(screen.getByText("Suica振替")).toBeInTheDocument();
        expect(screen.queryByText("ビルトイン・テンプレート")).not.toBeInTheDocument();
        expect(screen.queryByText("給与振込")).not.toBeInTheDocument();
      });

      // 1. Create a category rule
      bffRequest.mockResolvedValueOnce({
        id: "rule-cat",
        name: "ランチ食費",
        enabled: true,
        priority: 100,
        condition: { field: "details", operator: "contains", value: "マクドナルド" },
        actionKind: "category",
        suggestedCategoryId: "cat-food",
      });

      const addBtn = screen.getByText("ルールを追加");
      fireEvent.click(addBtn);
      const dialog = screen.getByRole("dialog", { name: "新規インポートルール" });
      fireEvent.keyDown(dialog, { key: "Escape" });
      await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
      fireEvent.click(addBtn);

      const nameInput = screen.getByPlaceholderText("例: Suicaチャージ");
      fireEvent.change(nameInput, { target: { value: "ランチ食費" } });

      const matchInput = screen.getByPlaceholderText("例: スイカ");
      fireEvent.change(matchInput, { target: { value: "マクドナルド" } });

      const categorySelect = screen.getByLabelText("提案カテゴリ");
      fireEvent.change(categorySelect, { target: { value: "cat-food" } });

      const submitBtn = screen.getByText("作成する");
      fireEvent.click(submitBtn);

      await waitFor(() => {
        expect(bffRequest).toHaveBeenCalledWith(
          "/banks/mufg/rules",
          expect.objectContaining({
            method: "POST",
            json: {
              name: "ランチ食費",
              priority: 100,
              condition: {
                field: "details",
                operator: "contains",
                value: "マクドナルド",
              },
              actionKind: "category",
              suggestedCategoryId: "cat-food",
              suggestedTargetAccountId: null,
              applicationMode: "auto",
            },
          }),
        );
      });

      // 2. Create a transfer target rule
      bffRequest.mockResolvedValueOnce({
        id: "rule-transfer",
        name: "PayPayチャージ",
        enabled: true,
        priority: 100,
        condition: { field: "details", operator: "contains", value: "ペイペイ" },
        actionKind: "transfer_target",
        suggestedTargetAccountId: "acc-paypay",
      });

      fireEvent.click(screen.getByText("ルールを追加"));

      const nameInput2 = screen.getByPlaceholderText("例: Suicaチャージ");
      fireEvent.change(nameInput2, { target: { value: "PayPayチャージ" } });

      const matchInput2 = screen.getByPlaceholderText("例: スイカ");
      fireEvent.change(matchInput2, { target: { value: "ペイペイ" } });

      const actionKindSelect = screen.getByLabelText("アクション種別");
      fireEvent.change(actionKindSelect, { target: { value: "transfer_target" } });

      const sourceAccountSelect = screen.getByLabelText("対象MUFG口座");
      expect(sourceAccountSelect).toHaveValue("acc-mufg");

      const targetAccountSelect = screen.getByLabelText("振替先口座");
      expect(
        Array.from((targetAccountSelect as HTMLSelectElement).options).map((option) => option.value),
      ).toEqual(["", "acc-suica", "acc-paypay"]);
      fireEvent.change(targetAccountSelect, { target: { value: "acc-paypay" } });

      fireEvent.click(screen.getByText("作成する"));

      await waitFor(() => {
        expect(bffRequest).toHaveBeenCalledWith(
          "/banks/mufg/rules",
          expect.objectContaining({
            method: "POST",
            json: {
              name: "PayPayチャージ",
              priority: 100,
              condition: {
                field: "details",
                operator: "contains",
                value: "ペイペイ",
              },
              actionKind: "transfer_target",
              sourceAccountId: "acc-mufg",
              suggestedCategoryId: null,
              suggestedTargetAccountId: "acc-paypay",
              applicationMode: "auto",
            },
          }),
        );
      });
    });
  });

  describe("TransactionDetailView with Bank Provenance", () => {
    it("renders source mode badge and reset button when reset is available", () => {
      const mockReset = vi.fn();
      const transaction: Transaction = {
        transactionId: "tx-1",
        type: "expense",
        amount: 3500,
        currency: "JPY",
        txnDate: "2026-07-15",
        accountId: "acc-1",
        note: "Modified note",
        source: {
          providerCode: 101,
          providerKey: "mufg",
          mode: "STRICT",
          resetAvailable: true,
        },
      };

      render(<TransactionDetailView transaction={transaction} onResetFromSource={mockReset} />);

      expect(screen.getByText("MUFG · 原本")).toBeInTheDocument();
      const resetButton = screen.getByText("transactions.buttons.resetFromSource");
      expect(resetButton).toBeInTheDocument();

      fireEvent.click(resetButton);
      expect(mockReset).toHaveBeenCalledWith(transaction);
    });

    it("labels an edited MUFG transaction without exposing the transport mode", () => {
      const transaction: Transaction = {
        transactionId: "tx-edited",
        type: "expense",
        amount: 1200,
        currency: "JPY",
        txnDate: "2026-07-16",
        accountId: "acc-1",
        source: {
          providerCode: 101,
          providerKey: "mufg",
          mode: "FLEXIBLE",
          resetAvailable: true,
        },
      };

      render(<TransactionDetailView transaction={transaction} />);

      expect(screen.getByText("MUFG · 編集")).toBeInTheDocument();
      expect(screen.queryByText(/FLEXIBLE/)).not.toBeInTheDocument();
    });
  });
});

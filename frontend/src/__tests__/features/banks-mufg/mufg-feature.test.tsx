import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";

vi.mock("next/link", () => ({
  default: ({ href, children, ...rest }: any) => (
    <a href={href} {...rest}>
      {children}
    </a>
  ),
}));

vi.mock("../../../components/i18n-provider", () => ({
  useI18n: () => ({
    t: (k: string) => k,
    lang: "ja",
  }),
}));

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
    it("renders readiness banner and navigation cards when accounts exist", async () => {
      bffRequest.mockResolvedValueOnce({
        eligibleAccounts: [
          { id: "acc-1", name: "三菱UFJ普通", currency: "JPY", type: "BANK", active: true, currentBalance: 100000 },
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
        expect(screen.getByText(/三菱UFJ銀行（MUFG Direct）明細インポート/)).toBeInTheDocument();
        expect(screen.getByText(/MUFG 口座が設定されています/)).toBeInTheDocument();
        expect(screen.getByText(/三菱UFJ普通/)).toBeInTheDocument();
        expect(screen.getByText("給与振込")).toBeInTheDocument();
      });
    });

    it("renders empty state with prefilled account creation CTA when not ready", async () => {
      bffRequest.mockResolvedValueOnce({
        eligibleAccounts: [],
        availableRules: [],
        availableTemplates: [],
        ready: false,
      });

      render(<MufgHubScreen />);

      await waitFor(() => {
        expect(screen.getByText(/MUFG 口座の登録が必要です/)).toBeInTheDocument();
        const cta = screen.getByRole("link", { name: "MUFG口座を作成" });
        expect(cta).toHaveAttribute("href", "/accounts?create=1&providerCode=101&type=bank&currency=JPY&name=三菱UFJ銀行");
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
        expect(cta).toHaveAttribute("href", "/accounts?create=1&providerCode=101&type=bank&currency=JPY&name=三菱UFJ銀行");
      });
    });

    it("allows uploading CSV and viewing preview with duplicates and rule chips", async () => {
      bffRequest.mockResolvedValueOnce({
        eligibleAccounts: [
          { id: "acc-1", name: "三菱UFJ普通", currency: "JPY", type: "BANK", active: true, currentBalance: 100000 },
        ],
        availableRules: [],
        availableTemplates: [],
        ready: true,
      });

      render(<MufgImportScreen />);

      await waitFor(() => {
        expect(screen.getByText(/1. CSVファイルの選択/)).toBeInTheDocument();
        expect(screen.getByText(/厳格モード/)).toBeInTheDocument();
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
      const file = new File(["dummy content"], "mufg_202607.csv", { type: "text/csv" });
      fireEvent.change(fileInput, { target: { files: [file] } });

      const parseButton = screen.getByText("CSVを解析してプレビュー");
      fireEvent.click(parseButton);

      await waitFor(() => {
        expect(screen.getByText("スイカ")).toBeInTheDocument();
        expect(screen.getByText("Suicaチャージ")).toBeInTheDocument();
        expect(screen.getByText("新規")).toBeInTheDocument();
        expect(screen.getByText("重複")).toBeInTheDocument();
      });
    });
  });

  describe("MufgRulesScreen", () => {
    it("lists rules and handles template activation and rule creation with operator and category", async () => {
      bffRequest
        .mockResolvedValueOnce([
          {
            id: "rule-1",
            name: "Suica振替",
            enabled: true,
            priority: 10,
            condition: { field: "details", operator: "contains", value: "スイカ" },
            actionKind: "transfer_target",
          },
        ])
        .mockResolvedValueOnce([
          {
            key: "salary",
            name: "給与振込",
            description: "給与の自動仕訳",
            actionKind: "category",
          },
        ]);

      render(<MufgRulesScreen />);

      await waitFor(() => {
        expect(screen.getByText("MUFG インポートルール管理")).toBeInTheDocument();
        expect(screen.getByText("Suica振替")).toBeInTheDocument();
        expect(screen.getByText("給与振込")).toBeInTheDocument();
      });

      // Test opening rule creation modal and creating rule
      bffRequest.mockResolvedValueOnce({
        id: "rule-2",
        name: "PayPay振替",
        enabled: true,
        priority: 100,
        condition: { field: "details", operator: "contains", value: "ペイペイ" },
        actionKind: "transfer_target",
      });

      const addBtn = screen.getByText("ルールを追加");
      fireEvent.click(addBtn);

      const nameInput = screen.getByPlaceholderText("例: Suicaチャージ");
      fireEvent.change(nameInput, { target: { value: "PayPay振替" } });

      const matchInput = screen.getByPlaceholderText("例: スイカ");
      fireEvent.change(matchInput, { target: { value: "ペイペイ" } });

      const submitBtn = screen.getByText("作成する");
      fireEvent.click(submitBtn);

      await waitFor(() => {
        expect(bffRequest).toHaveBeenCalledWith(
          "/banks/mufg/rules",
          expect.objectContaining({
            method: "POST",
            json: {
              name: "PayPay振替",
              priority: 100,
              condition: {
                field: "details",
                operator: "contains",
                value: "ペイペイ",
              },
              actionKind: "category",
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

      render(
        <TransactionDetailView
          transaction={transaction}
          onResetFromSource={mockReset}
        />
      );

      expect(screen.getByText(/MUFG/)).toBeInTheDocument();
      const resetButton = screen.getByText("transactions.buttons.resetFromSource");
      expect(resetButton).toBeInTheDocument();

      fireEvent.click(resetButton);
      expect(mockReset).toHaveBeenCalledWith(transaction);
    });
  });
});

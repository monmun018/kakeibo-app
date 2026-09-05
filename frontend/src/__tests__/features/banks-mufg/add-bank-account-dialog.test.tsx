import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, fireEvent, waitFor } from "@testing-library/react";

const { bffRequest } = vi.hoisted(() => ({ bffRequest: vi.fn() }));
vi.mock("../../../lib/bff-request", () => ({ bffRequest }));

vi.mock("../../../components/notification-provider", () => ({
  useNotification: () => ({
    success: vi.fn(),
    error: vi.fn(),
    warning: vi.fn(),
    info: vi.fn(),
    notify: vi.fn(),
    close: vi.fn(),
  }),
}));

import { AddBankAccountDialog } from "../../../features/banks-mufg/AddBankAccountDialog";

describe("AddBankAccountDialog", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("renders with MUFG pre-selected and suggests default name", () => {
    render(<AddBankAccountDialog open={true} onClose={vi.fn()} onCreated={vi.fn()} />);

    expect(screen.getByText("銀行口座を連携・追加")).toBeInTheDocument();
    expect(screen.getByText("三菱UFJ銀行")).toBeInTheDocument();
    expect(screen.getByDisplayValue("三菱UFJ銀行 普通預金")).toBeInTheDocument();
    expect(screen.getByDisplayValue("JPY (日本円)")).toBeInTheDocument();
    expect(screen.getByDisplayValue("0")).toBeInTheDocument();
  });

  it("updates suggested name when clicking a preset chip", () => {
    render(<AddBankAccountDialog open={true} onClose={vi.fn()} onCreated={vi.fn()} />);

    const salaryPreset = screen.getByRole("button", { name: "給与口座" });
    fireEvent.click(salaryPreset);

    expect(screen.getByDisplayValue("三菱UFJ銀行 給与口座")).toBeInTheDocument();
  });

  it("switches provider and updates name suggestion", () => {
    render(<AddBankAccountDialog open={true} onClose={vi.fn()} onCreated={vi.fn()} />);

    const smbcButton = screen.getByRole("button", { name: /三井住友銀行/ });
    fireEvent.click(smbcButton);

    expect(screen.getByDisplayValue("三井住友銀行 普通預金")).toBeInTheDocument();
    expect(
      screen.getByText(/現在、CSV明細インポートに対応しているのは三菱UFJ銀行のみです/),
    ).toBeInTheDocument();
  });

  it("shows error when account name is blank", async () => {
    render(<AddBankAccountDialog open={true} onClose={vi.fn()} onCreated={vi.fn()} />);

    const input = screen.getByDisplayValue("三菱UFJ銀行 普通預金");
    fireEvent.change(input, { target: { value: "   " } });

    const submitBtn = screen.getByRole("button", { name: "口座を登録" });
    fireEvent.click(submitBtn);

    expect(await screen.findByRole("alert")).toHaveTextContent("口座名を入力してください");
    expect(bffRequest).not.toHaveBeenCalled();
  });

  it("submits account creation successfully and triggers onCreated and onClose", async () => {
    const handleClose = vi.fn();
    const handleCreated = vi.fn();

    bffRequest.mockResolvedValueOnce({
      id: "acc-101",
      name: "三菱UFJ銀行 生活費口座",
      type: "bank",
      currency: "JPY",
      providerCode: 101,
    });

    render(<AddBankAccountDialog open={true} onClose={handleClose} onCreated={handleCreated} />);

    const input = screen.getByDisplayValue("三菱UFJ銀行 普通預金");
    fireEvent.change(input, { target: { value: "三菱UFJ銀行 生活費口座" } });

    const balanceInput = screen.getByDisplayValue("0");
    fireEvent.change(balanceInput, { target: { value: "50000" } });

    const submitBtn = screen.getByRole("button", { name: "口座を登録" });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(bffRequest).toHaveBeenCalledWith(
        "/accounts",
        expect.objectContaining({
          method: "POST",
          json: {
            name: "三菱UFJ銀行 生活費口座",
            type: "bank",
            currency: "JPY",
            startingBalance: 50000,
            icon: "landmark",
            color: "#ef4444",
            providerCode: 101,
          },
        }),
      );
      expect(handleCreated).toHaveBeenCalledWith("三菱UFJ銀行 生活費口座");
      expect(handleClose).toHaveBeenCalled();
    });
  });

  it("submits SMBC account with valid SMBC hex color", async () => {
    const handleClose = vi.fn();
    const handleCreated = vi.fn();

    bffRequest.mockResolvedValueOnce({
      id: "acc-102",
      name: "三井住友銀行 普通預金",
      type: "bank",
      currency: "JPY",
      providerCode: 102,
    });

    render(<AddBankAccountDialog open={true} onClose={handleClose} onCreated={handleCreated} />);

    const smbcButton = screen.getByRole("button", { name: /三井住友銀行/ });
    fireEvent.click(smbcButton);

    const submitBtn = screen.getByRole("button", { name: "口座を登録" });
    fireEvent.click(submitBtn);

    await waitFor(() => {
      expect(bffRequest).toHaveBeenCalledWith(
        "/accounts",
        expect.objectContaining({
          method: "POST",
          json: expect.objectContaining({
            name: "三井住友銀行 普通預金",
            type: "bank",
            currency: "JPY",
            color: "#10b981",
            providerCode: 102,
          }),
        }),
      );
    });
  });

  it("displays server error message if creation fails", async () => {
    bffRequest.mockRejectedValueOnce(new Error("口座の登録に失敗しました (重複)"));

    render(<AddBankAccountDialog open={true} onClose={vi.fn()} onCreated={vi.fn()} />);

    const submitBtn = screen.getByRole("button", { name: "口座を登録" });
    fireEvent.click(submitBtn);

    expect(await screen.findByRole("alert")).toHaveTextContent("口座の登録に失敗しました (重複)");
  });
});

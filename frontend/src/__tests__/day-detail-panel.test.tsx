import { fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { DayDetailPanel, type DayDetailItem } from "../features/calendar/components/DayDetailPanel";

const labels = {
  income: "Income",
  expense: "Expense",
  transfer: "Transfer",
  net: "Net",
  txns: "transactions",
  uncategorized: "Uncategorized",
  noTransactions: "No transactions",
  loading: "Loading day",
  hint: "Double click a day",
  addLabel: "Add",
  editLabel: "Edit",
  deleteLabel: "Delete",
  transferLabel: "Transfer",
  dragToAnother: "Drag to another day",
};

const item: DayDetailItem = {
  id: "tx-1",
  type: "expense",
  accountId: "account-1",
  accountName: "Cash",
  categoryId: "food",
  categoryName: "Food",
  amount: 1200,
  currency: "JPY",
  txnDate: "2026-07-18",
  note: "Lunch",
};

function renderPanel(overrides: Partial<React.ComponentProps<typeof DayDetailPanel>> = {}) {
  const props: React.ComponentProps<typeof DayDetailPanel> = {
    selectedDate: new Date(2026, 6, 18),
    locale: "en-US",
    items: [],
    income: 0,
    expense: 0,
    transferCount: 0,
    net: 0,
    loading: false,
    labels,
    onAdd: vi.fn(),
    onEdit: vi.fn(),
    onDeleteRequest: vi.fn(),
    onDragStart: vi.fn(),
    ...overrides,
  };
  return { ...render(<DayDetailPanel {...props} />), props };
}

describe("DayDetailPanel shared presentation", () => {
  it("uses compact canonical loading and empty states", () => {
    const loading = renderPanel({ loading: true });
    expect(loading.container.querySelector('[data-ui="loading-state"]')).toHaveAttribute(
      "data-variant",
      "compact",
    );
    loading.unmount();

    const onAdd = vi.fn();
    const empty = renderPanel({ onAdd });
    expect(empty.container.querySelector('[data-ui="empty-state"]')).toHaveAttribute(
      "data-variant",
      "compact",
    );
    const addButton = screen.getByRole("button", { name: "Add" });
    expect(addButton).toBeInTheDocument();
    fireEvent.click(addButton);
    expect(onAdd).toHaveBeenCalledTimes(1);
  });

  it("keeps row activation, nested delete, and drag behavior separate", async () => {
    const user = userEvent.setup();
    const onEdit = vi.fn();
    const onDeleteRequest = vi.fn();
    const onDragStart = vi.fn();
    const { container } = renderPanel({
      items: [item],
      expense: 1200,
      net: -1200,
      onEdit,
      onDeleteRequest,
      onDragStart,
    });

    const row = container.querySelector('[data-ui="transaction-row"]') as HTMLElement;
    expect(row).toBeInTheDocument();
    row.focus();
    await user.keyboard("{Enter}");
    expect(onEdit).toHaveBeenCalledWith(item);

    await user.click(screen.getByRole("button", { name: "Delete" }));
    expect(onDeleteRequest).toHaveBeenCalledWith(item);
    expect(onEdit).toHaveBeenCalledTimes(1);

    fireEvent.dragStart(row);
    expect(onDragStart).toHaveBeenCalledTimes(1);
  });
});

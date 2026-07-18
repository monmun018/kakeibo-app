import { fireEvent, render, screen, within } from "@testing-library/react";
import { describe, expect, it, vi } from "vitest";
import {
  CalendarDayCell,
  type CalendarDayCellAggregate,
} from "../components/calendar/CalendarDayCell";
import { formatCalendarCompactAmount } from "../lib/calendar-compact-amount";

const baseAggregate: CalendarDayCellAggregate = {
  incomeTotal: 0,
  expenseTotal: 0,
  net: 0,
  incomeCount: 0,
  expenseCount: 0,
  transferCount: 0,
  transactionCount: 0,
  topCategories: [],
};

function renderCell(
  aggregate?: CalendarDayCellAggregate,
  callbacks: Partial<React.ComponentProps<typeof CalendarDayCell>> = {},
) {
  const props: React.ComponentProps<typeof CalendarDayCell> = {
    date: new Date(2026, 6, 12),
    dateKey: "2026-07-12",
    aggregate,
    isCurrentMonth: true,
    isToday: false,
    isSelected: false,
    isTopExpense: false,
    isIncomePositive: false,
    isDragOver: false,
    locale: "en-US",
    currency: "JPY",
    ariaLabel: "July 12, 3 expenses, 2 incomes",
    txnsLabel: "transactions",
    addLabel: "Add transaction",
    onSelect: vi.fn(),
    onAdd: vi.fn(),
    onDragOver: vi.fn(),
    onDragLeave: vi.fn(),
    onDrop: vi.fn(),
    onKeyDown: vi.fn(),
    ...callbacks,
  };
  return { ...render(<CalendarDayCell {...props} />), props };
}

describe("calendar compact amount", () => {
  it("uses deterministic lower-case compact suffixes", () => {
    expect(formatCalendarCompactAmount(980, "ja-JP", "JPY")).toBe("¥980");
    expect(formatCalendarCompactAmount(4_800, "en-US", "JPY")).toBe("¥4.8k");
    expect(formatCalendarCompactAmount(120_000, "en-US", "JPY")).toBe("¥120k");
    expect(formatCalendarCompactAmount(1_500_000, "en-US")).toBe("1.5m");
  });
});

describe("CalendarDayCell mobile presentation", () => {
  it("shows only the day for an empty date", () => {
    const { container } = renderCell(baseAggregate);
    const mobile = container.querySelector('[data-ui="calendar-day-mobile"]') as HTMLElement;

    expect(mobile).toHaveTextContent("12");
    expect(mobile).not.toHaveTextContent(/[↓↑↔]/);
  });

  it("shows expense count and amount for an expense-only date", () => {
    const { container } = renderCell({
      ...baseAggregate,
      expenseTotal: 4_800,
      net: -4_800,
      expenseCount: 3,
      transactionCount: 3,
    });
    const mobile = container.querySelector('[data-ui="calendar-day-mobile"]') as HTMLElement;

    expect(mobile).toHaveTextContent("↓3 ¥4.8k");
  });

  it("shows income count without amount for an income-only date", () => {
    const { container } = renderCell({
      ...baseAggregate,
      incomeTotal: 1_500,
      net: 1_500,
      incomeCount: 2,
      transactionCount: 2,
    });
    const mobile = container.querySelector('[data-ui="calendar-day-mobile"]') as HTMLElement;

    expect(mobile).toHaveTextContent("↑2");
    expect(mobile).not.toHaveTextContent("1.5k");
  });

  it("shows both compact amounts for a mixed date and preserves desktop details", () => {
    const { container } = renderCell({
      ...baseAggregate,
      incomeTotal: 1_500,
      expenseTotal: 4_800,
      net: -3_300,
      incomeCount: 2,
      expenseCount: 3,
      transactionCount: 5,
      topCategories: [{ categoryId: "food", categoryName: "Food", amount: 4_800 }],
    });
    const mobile = container.querySelector('[data-ui="calendar-day-mobile"]') as HTMLElement;
    const desktop = container.querySelector('[data-ui="calendar-day-desktop"]') as HTMLElement;

    expect(mobile).toHaveTextContent("↓3 ¥4.8k");
    expect(mobile).toHaveTextContent("↑2 ¥1.5k");
    expect(mobile).not.toHaveTextContent("transactions");
    expect(mobile.querySelector("button")).not.toBeInTheDocument();

    expect(desktop).toHaveTextContent("-3,300");
    expect(desktop).toHaveTextContent("5 transactions");
    expect(within(desktop).getByLabelText("Food")).toBeInTheDocument();
    expect(within(desktop).getByRole("button", { name: "Add transaction" })).toHaveClass("hidden", "md:inline-flex");
  });

  it("shows transfer activity without making the date look empty", () => {
    const { container } = renderCell({
      ...baseAggregate,
      transferCount: 2,
      transactionCount: 2,
    });
    const mobile = container.querySelector('[data-ui="calendar-day-mobile"]') as HTMLElement;

    expect(mobile).toHaveTextContent("↔2");
  });

  it("keeps all interactions on the accessible outer cell", () => {
    const onSelect = vi.fn();
    const onAdd = vi.fn();
    const onDragOver = vi.fn();
    const onDragLeave = vi.fn();
    const onDrop = vi.fn();
    const onKeyDown = vi.fn();
    renderCell(baseAggregate, { onSelect, onAdd, onDragOver, onDragLeave, onDrop, onKeyDown });

    const cell = screen.getByRole("button", { name: "July 12, 3 expenses, 2 incomes" });
    fireEvent.click(cell);
    fireEvent.doubleClick(cell);
    fireEvent.keyDown(cell, { key: "Enter" });
    fireEvent.dragOver(cell);
    fireEvent.dragLeave(cell);
    fireEvent.drop(cell);

    expect(onSelect).toHaveBeenCalledTimes(1);
    expect(onAdd).toHaveBeenCalledTimes(1);
    expect(onKeyDown).toHaveBeenCalledTimes(1);
    expect(onDragOver).toHaveBeenCalledTimes(1);
    expect(onDragLeave).toHaveBeenCalledTimes(1);
    expect(onDrop).toHaveBeenCalledTimes(1);
  });
});

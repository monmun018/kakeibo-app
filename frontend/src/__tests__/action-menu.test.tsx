import React from "react";
import { render, screen, fireEvent } from "@testing-library/react";
import { describe, it, expect, vi, beforeEach } from "vitest";
import { ActionMenu } from "../components/ui/action-menu";
import { Pencil, Trash2 } from "lucide-react";

describe("ActionMenu component", () => {
  beforeEach(() => {
    global.ResizeObserver = class {
      observe() {}
      unobserve() {}
      disconnect() {}
    };
  });

  it("renders trigger button and reveals items on click", async () => {
    const handleEdit = vi.fn();
    const handleDelete = vi.fn();

    render(
      <ActionMenu
        items={[
          {
            label: "Edit item",
            icon: Pencil,
            onClick: handleEdit,
          },
          {
            label: "Delete item",
            icon: Trash2,
            variant: "danger",
            onClick: handleDelete,
          },
        ]}
      />,
    );

    const triggerBtn = screen.getByRole("button", { name: "Actions" });
    expect(triggerBtn).toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: "Edit item" })).not.toBeInTheDocument();

    fireEvent.click(triggerBtn);

    const editItem = await screen.findByRole("menuitem", { name: "Edit item" });
    const deleteItem = await screen.findByRole("menuitem", { name: "Delete item" });

    expect(editItem).toBeInTheDocument();
    expect(deleteItem).toBeInTheDocument();

    fireEvent.click(deleteItem);
    expect(handleDelete).toHaveBeenCalledTimes(1);
    expect(handleEdit).not.toHaveBeenCalled();
  });

  it("handles disabled items correctly", async () => {
    const handleDisabled = vi.fn();

    render(
      <ActionMenu
        items={[
          {
            label: "Disabled action",
            onClick: handleDisabled,
            disabled: true,
          },
        ]}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Actions" }));

    const disabledItem = await screen.findByRole("menuitem", { name: "Disabled action" });
    expect(disabledItem).toBeDisabled();

    fireEvent.click(disabledItem);
    expect(handleDisabled).not.toHaveBeenCalled();
  });

  it("renders with align='left' anchor configuration without errors", async () => {
    render(
      <ActionMenu
        align="left"
        items={[
          {
            label: "Left aligned item",
            onClick: vi.fn(),
          },
        ]}
      />,
    );

    fireEvent.click(screen.getByRole("button", { name: "Actions" }));
    expect(await screen.findByRole("menuitem", { name: "Left aligned item" })).toBeInTheDocument();
  });

  it("renders within an overflow-hidden parent and remains interactive via portal", async () => {
    const handleDelete = vi.fn();

    render(
      <div style={{ overflow: "hidden", height: "40px" }}>
        <ActionMenu
          items={[
            {
              label: "Delete Category",
              variant: "danger",
              onClick: handleDelete,
            },
          ]}
        />
      </div>,
    );

    fireEvent.click(screen.getByRole("button", { name: "Actions" }));

    const deleteItem = await screen.findByRole("menuitem", { name: "Delete Category" });
    expect(deleteItem).toBeInTheDocument();
    fireEvent.click(deleteItem);
    expect(handleDelete).toHaveBeenCalledTimes(1);
  });
});

"use client";

import { Monitor, Smartphone } from "lucide-react";
import { useViewMode } from "../hooks/use-view-mode";
import { cn } from "../lib/cn";

export function ViewModeToggle({ collapsed = false }: { collapsed?: boolean }) {
  const { mode, setMode } = useViewMode();

  return (
    <div
      className={cn(
        "flex items-center gap-1 rounded-[10px] bg-[var(--color-bg-subtle)] p-1",
        collapsed ? "flex-col" : "flex-row justify-center",
      )}
      role="group"
      aria-label="View mode switcher"
    >
      <button
        type="button"
        onClick={() => setMode("desktop")}
        className={cn(
          "inline-flex h-7 w-7 items-center justify-center rounded-[8px] transition-all duration-150",
          mode === "desktop"
            ? "bg-[var(--color-surface-default)] text-[var(--brand)] shadow-[var(--shadow-soft)] border border-[var(--color-border-subtle)]"
            : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]",
        )}
        title="Desktop Mode"
        aria-pressed={mode === "desktop"}
      >
        <Monitor className="h-4 w-4" />
      </button>

      <button
        type="button"
        onClick={() => setMode("mobile")}
        className={cn(
          "inline-flex h-7 w-7 items-center justify-center rounded-[8px] transition-all duration-150",
          mode === "mobile"
            ? "bg-[var(--color-surface-default)] text-[var(--brand)] shadow-[var(--shadow-soft)] border border-[var(--color-border-subtle)]"
            : "text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]",
        )}
        title="Mobile Mode"
        aria-pressed={mode === "mobile"}
      >
        <Smartphone className="h-4 w-4" />
      </button>
    </div>
  );
}

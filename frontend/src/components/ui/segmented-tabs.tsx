"use client";

import { ComponentType, ReactNode } from "react";
import { cn } from "../../lib/cn";

export type SegmentedOption<T extends string = string> = {
  value: T;
  label: ReactNode;
  icon?: ComponentType<{ className?: string }>;
  count?: number;
};

type Props<T extends string = string> = {
  options: SegmentedOption<T>[];
  value: T;
  onChange: (value: T) => void;
  size?: "sm" | "md";
  className?: string;
};

export function SegmentedTabs<T extends string = string>({
  options,
  value,
  onChange,
  size = "md",
  className,
}: Props<T>) {
  return (
    <div
      role="tablist"
      className={cn(
        "inline-flex shrink-0 max-w-full items-center gap-0.5 sm:gap-1 overflow-x-auto no-scrollbar rounded-[12px] bg-[var(--color-bg-subtle)] p-1",
        size === "sm" && "h-9",
        className,
      )}
    >
      {options.map((opt) => {
        const isActive = opt.value === value;
        const Icon = opt.icon;

        return (
          <button
            key={opt.value}
            type="button"
            role="tab"
            aria-selected={isActive}
            onClick={() => onChange(opt.value)}
            className={cn(
              "inline-flex shrink-0 whitespace-nowrap items-center justify-center gap-1 sm:gap-1.5 transition-all duration-150 ease-out",
              size === "sm"
                ? "h-7 rounded-[9px] px-2.5 text-xs"
                : "h-7 sm:h-8 rounded-[8px] sm:rounded-[9px] px-2.5 sm:px-3.5 text-xs sm:text-sm",
              isActive
                ? "bg-[var(--color-surface-default)] font-semibold text-[var(--color-text-strong)] shadow-[var(--shadow-soft)] border border-[var(--color-border-subtle)]"
                : "font-medium text-[var(--color-text-muted)] hover:text-[var(--color-text-strong)]",
            )}
          >
            {Icon ? <Icon className={cn(size === "sm" ? "h-3.5 w-3.5" : "h-4 w-4")} /> : null}
            <span>{opt.label}</span>
            {typeof opt.count === "number" ? (
              <span
                className={cn(
                  "ml-1 rounded-full px-1.5 py-0.2 text-[10px] font-semibold",
                  isActive
                    ? "bg-[var(--color-bg-emphasis)] text-[var(--color-text-strong)]"
                    : "bg-[var(--color-bg-subtle)] text-[var(--color-text-muted)]",
                )}
              >
                {opt.count}
              </span>
            ) : null}
          </button>
        );
      })}
    </div>
  );
}

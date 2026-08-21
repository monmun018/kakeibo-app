import { ComponentPropsWithoutRef, ElementType, ReactNode } from "react";
import { cn } from "../../lib/cn";

type SurfaceVariant = "default" | "muted" | "raised" | "interactive";
type SurfacePadding = "none" | "sm" | "md" | "lg";

type SurfaceProps<T extends ElementType> = {
  as?: T;
  variant?: SurfaceVariant;
  padding?: SurfacePadding;
  children?: ReactNode;
} & Omit<ComponentPropsWithoutRef<T>, "as" | "children">;

const variantClasses: Record<SurfaceVariant, string> = {
  default:
    "border-[var(--color-border-default)] bg-[var(--color-surface-default)] shadow-[var(--shadow-card)]",
  muted: "border-[var(--color-border-subtle)] bg-[var(--color-surface-muted)] shadow-none",
  raised:
    "border-[var(--color-border-default)] bg-[var(--color-surface-raised)] shadow-[var(--shadow-raised)]",
  interactive:
    "border-[var(--color-border-default)] bg-[var(--color-surface-default)] shadow-[var(--shadow-card)] transition-[border-color,background-color,box-shadow] duration-150 hover:border-[var(--color-border-strong)] hover:bg-[var(--color-surface-raised)]",
};

const paddingClasses: Record<SurfacePadding, string> = {
  none: "",
  sm: "p-4",
  md: "p-5",
  lg: "p-6",
};

export function Surface<T extends ElementType = "div">({
  as,
  variant = "default",
  padding = "md",
  className,
  children,
  ...props
}: SurfaceProps<T>) {
  const Component = as ?? "div";

  return (
    <Component
      {...props}
      className={cn(
        "rounded-[var(--radius-xl)] border",
        variantClasses[variant],
        paddingClasses[padding],
        className,
      )}
    >
      {children}
    </Component>
  );
}

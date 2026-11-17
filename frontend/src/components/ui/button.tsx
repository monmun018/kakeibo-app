"use client";

import { ButtonHTMLAttributes, ReactNode } from "react";
import { cn } from "../../lib/cn";

type ButtonVariant = "primary" | "secondary" | "danger" | "ghost" | "success";
type ButtonSize = "sm" | "md" | "lg";

type Props = ButtonHTMLAttributes<HTMLButtonElement> & {
  variant?: ButtonVariant;
  size?: ButtonSize;
  loading?: boolean;
  success?: boolean;
  loadingLabel?: ReactNode;
  successLabel?: ReactNode;
  leftIcon?: ReactNode;
  fullWidth?: boolean;
};

const variantClasses: Record<ButtonVariant, string> = {
  primary:
    "border-transparent bg-[var(--color-primary-800)] text-[var(--color-text-inverse)] shadow-[var(--shadow-button-primary)] hover:bg-[var(--color-primary-900)]",
  secondary:
    "border-[var(--color-border-default)] bg-[var(--color-surface-default)] text-[var(--color-text-strong)] shadow-[var(--shadow-button-secondary)] hover:bg-[var(--color-surface-raised)] hover:border-[var(--color-border-strong)]",
  danger:
    "border-transparent bg-[var(--color-error-700)] text-[var(--color-text-inverse)] shadow-[var(--shadow-button-secondary)] hover:bg-[var(--color-error-800)]",
  ghost:
    "border-transparent bg-transparent text-[var(--color-text-base)] hover:bg-[var(--color-surface-muted)] hover:text-[var(--color-text-strong)]",
  success:
    "border-transparent bg-[var(--color-success-700)] text-[var(--color-text-inverse)] shadow-[var(--shadow-button-secondary)] hover:bg-[var(--color-success-800)]",
};

const sizeClasses: Record<ButtonSize, string> = {
  sm: "h-9 px-3 label-md",
  md: "h-10 px-4 label-lg",
  lg: "h-11 px-4.5 label-lg",
};

export function buttonClassName({
  variant = "primary",
  size = "md",
  fullWidth = false,
  className,
}: {
  variant?: ButtonVariant;
  size?: ButtonSize;
  fullWidth?: boolean;
  className?: string;
} = {}) {
  return cn(
    "inline-flex shrink-0 items-center justify-center gap-1.5 whitespace-nowrap rounded-[12px] border font-semibold transition-[background-color,border-color,box-shadow,transform,color,filter] duration-150 ease-out motion-reduce:transition-none",
    "focus-visible:outline-none focus-visible:ring-4 focus-visible:ring-[var(--focus-ring)] focus-visible:ring-offset-0",
    "active:translate-y-px disabled:pointer-events-none disabled:opacity-60",
    variantClasses[variant],
    sizeClasses[size],
    fullWidth && "w-full",
    className,
  );
}

function SpinnerIcon() {
  return (
    <svg viewBox="0 0 24 24" className="h-4 w-4 animate-spin" fill="none" aria-hidden="true">
      <circle cx="12" cy="12" r="8" stroke="currentColor" strokeOpacity="0.28" strokeWidth="2" />
      <path d="M20 12a8 8 0 0 0-8-8" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" />
    </svg>
  );
}

function CheckIcon() {
  return (
    <svg viewBox="0 0 24 24" className="h-4 w-4" fill="none" aria-hidden="true">
      <circle cx="12" cy="12" r="8" stroke="currentColor" strokeWidth="1.8" />
      <path
        d="m8.5 12.4 2.2 2.2 4.8-4.8"
        stroke="currentColor"
        strokeWidth="1.8"
        strokeLinecap="round"
        strokeLinejoin="round"
      />
    </svg>
  );
}

export function Button({
  variant = "primary",
  size = "md",
  loading = false,
  success = false,
  loadingLabel,
  successLabel,
  leftIcon,
  fullWidth = false,
  className,
  disabled,
  children,
  ...props
}: Props) {
  const isDisabled = Boolean(disabled || loading);
  const content = loading ? (loadingLabel ?? children) : success ? (successLabel ?? children) : children;
  const icon = loading ? <SpinnerIcon /> : success ? <CheckIcon /> : leftIcon;

  return (
    <button
      {...props}
      disabled={isDisabled}
      aria-busy={loading || undefined}
      className={buttonClassName({ variant, size, fullWidth, className })}
    >
      {icon ? <span className="inline-flex shrink-0 items-center justify-center">{icon}</span> : null}
      <span className="inline-flex items-center gap-1.5">{content}</span>
    </button>
  );
}

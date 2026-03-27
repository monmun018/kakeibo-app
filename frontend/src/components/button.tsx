"use client";

import { ButtonHTMLAttributes, ReactNode } from "react";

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

function classes(...parts: Array<string | false | null | undefined>) {
  return parts.filter(Boolean).join(" ");
}

const variantClasses: Record<ButtonVariant, string> = {
  primary:
    "border-transparent bg-blue-600 text-white shadow-sm hover:bg-blue-700 hover:brightness-[1.02] active:translate-y-px active:scale-[0.985] active:duration-100",
  secondary:
    "border-slate-200 bg-white text-slate-700 shadow-sm hover:bg-slate-50 active:translate-y-px active:scale-[0.985] active:duration-100",
  danger:
    "border-transparent bg-rose-600 text-white shadow-sm hover:bg-rose-700 active:translate-y-px active:scale-[0.985] active:duration-100",
  ghost:
    "border-transparent bg-transparent text-slate-700 hover:bg-slate-100 active:translate-y-px active:scale-[0.985] active:duration-100",
  success:
    "border-transparent bg-emerald-600 text-white shadow-sm hover:bg-emerald-700 active:translate-y-px active:scale-[0.985] active:duration-100",
};

const sizeClasses: Record<ButtonSize, string> = {
  sm: "h-8 px-3 text-xs",
  md: "h-10 px-4 text-sm",
  lg: "h-11 px-5 text-sm",
};

function SpinnerIcon() {
  return (
    <svg viewBox="0 0 24 24" className="h-4 w-4 animate-spin" fill="none" aria-hidden="true">
      <circle cx="12" cy="12" r="8" stroke="currentColor" strokeOpacity="0.3" strokeWidth="2" />
      <path d="M20 12a8 8 0 0 0-8-8" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" />
    </svg>
  );
}

function CheckIcon() {
  return (
    <svg viewBox="0 0 24 24" className="h-4 w-4" fill="none" aria-hidden="true">
      <circle cx="12" cy="12" r="8" stroke="currentColor" strokeWidth="1.8" />
      <path d="m8.5 12.4 2.2 2.2 4.8-4.8" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" />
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
  const content =
    loading
      ? (loadingLabel ?? children)
      : success
        ? (successLabel ?? children)
        : children;
  const icon = loading ? <SpinnerIcon /> : success ? <CheckIcon /> : leftIcon;

  return (
    <button
      {...props}
      disabled={isDisabled}
      aria-busy={loading || undefined}
      className={classes(
        "inline-flex items-center justify-center gap-1.5 rounded-lg border font-semibold transition-[background-color,box-shadow,transform,filter] duration-200 ease-out motion-reduce:transition-none",
        "focus-visible:outline focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-blue-500",
        "disabled:pointer-events-none disabled:opacity-70",
        variantClasses[variant],
        sizeClasses[size],
        fullWidth && "w-full",
        className,
      )}
    >
      {icon}
      <span>{content}</span>
    </button>
  );
}

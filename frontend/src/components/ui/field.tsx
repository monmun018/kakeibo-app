import {
  ComponentPropsWithoutRef,
  ReactNode,
  SelectHTMLAttributes,
  TextareaHTMLAttributes,
  forwardRef,
  useId,
} from "react";
import { cn } from "../../lib/cn";

type FieldTone = "default" | "error";

type FieldFrameProps = {
  label?: ReactNode;
  helperText?: ReactNode;
  error?: ReactNode;
  wrapperClassName?: string;
  labelClassName?: string;
  helperClassName?: string;
  errorClassName?: string;
  controlId?: string;
};

function normalizeTone(error?: ReactNode): FieldTone {
  return error ? "error" : "default";
}

function labelId(id: string) {
  return `${id}-label`;
}

function helperId(id: string) {
  return `${id}-helper`;
}

function errorId(id: string) {
  return `${id}-error`;
}

const toneClasses: Record<FieldTone, string> = {
  default:
    "border-[var(--color-border-default)] bg-[rgba(255,255,255,0.96)] text-[var(--color-text-strong)] placeholder:text-[var(--color-text-muted)] hover:border-[var(--color-border-strong)] focus:border-[var(--color-primary-600)] focus:ring-4 focus:ring-[var(--focus-ring)]",
  error:
    "border-[var(--color-error-400)] bg-[rgba(255,255,255,0.96)] text-[var(--color-text-strong)] placeholder:text-[var(--color-text-muted)] focus:border-[var(--color-error-600)] focus:ring-4 focus:ring-[rgba(233,103,103,0.16)]",
};

export const fieldControlClassName =
  "body-md w-full rounded-[14px] border px-3.5 py-3 outline-none shadow-[var(--shadow-soft)] transition-[border-color,box-shadow,background-color] duration-150 disabled:cursor-not-allowed disabled:bg-[var(--color-surface-muted)] disabled:text-[var(--color-text-muted)]";

function describedBy(id: string, helperText?: ReactNode, error?: ReactNode) {
  return (
    [helperText ? helperId(id) : null, error ? errorId(id) : null].filter(Boolean).join(" ") || undefined
  );
}

function FieldFrame({
  label,
  helperText,
  error,
  wrapperClassName,
  labelClassName,
  helperClassName,
  errorClassName,
  controlId,
  children,
}: FieldFrameProps & { children: ReactNode }) {
  return (
    <label className={cn("block", wrapperClassName)} htmlFor={controlId}>
      {label ? (
        <span id={labelId(controlId!)} className={cn("field-label", labelClassName)}>
          {label}
        </span>
      ) : null}
      {children}
      {helperText ? (
        <span
          id={helperId(controlId!)}
          className={cn("body-sm mt-2 block text-[var(--color-text-muted)]", helperClassName)}
        >
          {helperText}
        </span>
      ) : null}
      {error ? (
        <span
          id={errorId(controlId!)}
          className={cn("body-sm mt-2 block font-medium text-[var(--color-error-800)]", errorClassName)}
        >
          {error}
        </span>
      ) : null}
    </label>
  );
}

type TextFieldProps = Omit<ComponentPropsWithoutRef<"input">, "size"> &
  FieldFrameProps & {
    controlClassName?: string;
  };

export const TextField = forwardRef<HTMLInputElement, TextFieldProps>(function TextField(
  {
    label,
    helperText,
    error,
    wrapperClassName,
    labelClassName,
    helperClassName,
    errorClassName,
    controlClassName,
    id,
    className,
    ...props
  },
  ref,
) {
  const generatedId = useId();
  const controlId = id ?? `field-${generatedId}`;
  const tone = normalizeTone(error);

  return (
    <FieldFrame
      label={label}
      helperText={helperText}
      error={error}
      wrapperClassName={wrapperClassName}
      labelClassName={labelClassName}
      helperClassName={helperClassName}
      errorClassName={errorClassName}
      controlId={controlId}
    >
      <input
        {...props}
        ref={ref}
        id={controlId}
        aria-labelledby={label ? labelId(controlId) : undefined}
        aria-invalid={error ? true : undefined}
        aria-describedby={describedBy(controlId, helperText, error)}
        className={cn(
          fieldControlClassName,
          toneClasses[tone],
          label ? "mt-2" : "",
          controlClassName,
          className,
        )}
      />
    </FieldFrame>
  );
});

type SelectFieldProps = SelectHTMLAttributes<HTMLSelectElement> &
  FieldFrameProps & {
    controlClassName?: string;
  };

export const SelectField = forwardRef<HTMLSelectElement, SelectFieldProps>(function SelectField(
  {
    label,
    helperText,
    error,
    wrapperClassName,
    labelClassName,
    helperClassName,
    errorClassName,
    controlClassName,
    id,
    className,
    children,
    ...props
  },
  ref,
) {
  const generatedId = useId();
  const controlId = id ?? `field-${generatedId}`;
  const tone = normalizeTone(error);

  return (
    <FieldFrame
      label={label}
      helperText={helperText}
      error={error}
      wrapperClassName={wrapperClassName}
      labelClassName={labelClassName}
      helperClassName={helperClassName}
      errorClassName={errorClassName}
      controlId={controlId}
    >
      <select
        {...props}
        ref={ref}
        id={controlId}
        aria-labelledby={label ? labelId(controlId) : undefined}
        aria-invalid={error ? true : undefined}
        aria-describedby={describedBy(controlId, helperText, error)}
        className={cn(
          fieldControlClassName,
          toneClasses[tone],
          label ? "mt-2" : "",
          "appearance-none pr-10 font-medium",
          controlClassName,
          className,
        )}
      >
        {children}
      </select>
    </FieldFrame>
  );
});

type TextareaFieldProps = TextareaHTMLAttributes<HTMLTextAreaElement> &
  FieldFrameProps & {
    controlClassName?: string;
  };

export const TextareaField = forwardRef<HTMLTextAreaElement, TextareaFieldProps>(function TextareaField(
  {
    label,
    helperText,
    error,
    wrapperClassName,
    labelClassName,
    helperClassName,
    errorClassName,
    controlClassName,
    id,
    className,
    ...props
  },
  ref,
) {
  const generatedId = useId();
  const controlId = id ?? `field-${generatedId}`;
  const tone = normalizeTone(error);

  return (
    <FieldFrame
      label={label}
      helperText={helperText}
      error={error}
      wrapperClassName={wrapperClassName}
      labelClassName={labelClassName}
      helperClassName={helperClassName}
      errorClassName={errorClassName}
      controlId={controlId}
    >
      <textarea
        {...props}
        ref={ref}
        id={controlId}
        aria-labelledby={label ? labelId(controlId) : undefined}
        aria-invalid={error ? true : undefined}
        aria-describedby={describedBy(controlId, helperText, error)}
        className={cn(
          fieldControlClassName,
          toneClasses[tone],
          label ? "mt-2" : "",
          "min-h-[104px] resize-y",
          controlClassName,
          className,
        )}
      />
    </FieldFrame>
  );
});

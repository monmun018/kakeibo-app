"use client";

import { useLayoutEffect, useRef, useState, type FocusEvent, type MouseEvent } from "react";
import { createPortal } from "react-dom";

/** Provides a shared, dismissible label for icon-only sidebar controls. */
export function useCollapsedTooltip(enabled: boolean, label: string) {
  const [position, setPosition] = useState<{ left: number; top: number } | null>(null);
  const anchor = useRef<HTMLElement | null>(null);
  const tooltip = useRef<HTMLSpanElement | null>(null);
  const hovered = useRef(false);
  const focused = useRef(false);
  const isVisible = enabled && position !== null;

  useLayoutEffect(() => {
    if (!enabled) {
      hovered.current = false;
      focused.current = false;
      return;
    }
    if (!isVisible) return;

    const dismiss = () => {
      hovered.current = false;
      focused.current = false;
      setPosition(null);
    };
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") dismiss();
    };
    window.addEventListener("scroll", dismiss, true);
    window.addEventListener("resize", dismiss);
    const onTransition = (event: TransitionEvent) => {
      if (
        event.propertyName === "width" &&
        event.target instanceof Element &&
        event.target.classList.contains("app-shell-sidebar")
      )
        dismiss();
    };
    window.addEventListener("transitionrun", onTransition, true);
    window.addEventListener("transitionend", onTransition, true);
    window.addEventListener("keydown", onKeyDown);
    return () => {
      window.removeEventListener("scroll", dismiss, true);
      window.removeEventListener("resize", dismiss);
      window.removeEventListener("transitionrun", onTransition, true);
      window.removeEventListener("transitionend", onTransition, true);
      window.removeEventListener("keydown", onKeyDown);
    };
  }, [enabled, isVisible]);

  // A hidden tooltip must never return when the sidebar is collapsed again.
  if (!enabled && position) setPosition(null);

  const show = (element: HTMLElement) => {
    if (!enabled) return;
    anchor.current = element;
    const rect = element.getBoundingClientRect();
    setPosition({ left: rect.right, top: rect.top + rect.height / 2 });
  };
  const props = {
    onMouseEnter: (event: MouseEvent<HTMLElement>) => {
      hovered.current = true;
      show(event.currentTarget);
    },
    onMouseLeave: (event: MouseEvent<HTMLElement>) => {
      if (event.relatedTarget instanceof Node && tooltip.current?.contains(event.relatedTarget)) return;
      hovered.current = false;
      if (!focused.current) setPosition(null);
    },
    onFocus: (event: FocusEvent<HTMLElement>) => {
      focused.current = event.currentTarget.matches(":focus-visible");
      if (focused.current) show(event.currentTarget);
    },
    onBlur: () => {
      focused.current = false;
      if (!hovered.current) setPosition(null);
    },
  };
  const content =
    enabled &&
    position &&
    createPortal(
      <span
        ref={tooltip}
        role="tooltip"
        style={{ left: position.left, top: position.top }}
        className="fixed z-50 -translate-y-1/2 pl-3"
        onMouseEnter={() => {
          hovered.current = true;
        }}
        onMouseLeave={(event) => {
          if (event.relatedTarget instanceof Node && anchor.current?.contains(event.relatedTarget)) return;
          hovered.current = false;
          if (!focused.current) setPosition(null);
        }}
      >
        <span className="block whitespace-nowrap rounded-xl border border-white/10 bg-[var(--color-neutral-950)] px-3 py-2 text-sm font-semibold text-white shadow-[var(--shadow-raised)]">
          {label}
        </span>
      </span>,
      document.body,
    );
  return { props, content };
}

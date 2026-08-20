"use client";

import { useEffect, useLayoutEffect } from "react";
import { type HeaderSlotConfig, useHeaderStore } from "../stores/header-store";

const useIsomorphicLayoutEffect = typeof window !== "undefined" ? useLayoutEffect : useEffect;

export function usePageHeader(config: HeaderSlotConfig, deps: unknown[] = []) {
  const setHeader = useHeaderStore((s) => s.setHeader);
  const clearHeader = useHeaderStore((s) => s.clearHeader);

  useIsomorphicLayoutEffect(() => {
    setHeader(config);
    return () => {
      clearHeader();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);
}

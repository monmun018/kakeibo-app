"use client";

import { useLayoutEffect } from "react";
import { type HeaderSlotConfig, useHeaderStore } from "../stores/header-store";

export function usePageHeader(config: HeaderSlotConfig, deps: unknown[] = []) {
  const setHeader = useHeaderStore((s) => s.setHeader);
  const clearHeader = useHeaderStore((s) => s.clearHeader);

  useLayoutEffect(() => {
    setHeader(config);
    return () => {
      clearHeader();
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);
}

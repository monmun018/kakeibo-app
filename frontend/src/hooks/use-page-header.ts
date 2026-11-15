"use client";

import { usePathname } from "next/navigation";
import { useLayoutEffect } from "react";
import { type HeaderSlotConfig, useHeaderStore } from "../stores/header-store";

export function usePageHeader(config: HeaderSlotConfig, deps: unknown[] = []) {
  const pathname = usePathname();
  const setHeader = useHeaderStore((s) => s.setHeader);
  const clearHeader = useHeaderStore((s) => s.clearHeader);

  useLayoutEffect(() => {
    const ownerPath = config.ownerPath ?? pathname;
    setHeader({ ...config, ownerPath });
    return () => {
      clearHeader(ownerPath);
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [...deps, pathname]);
}

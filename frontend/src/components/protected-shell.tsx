"use client";

import { ReactNode, useMemo } from "react";
import { usePathname } from "next/navigation";
import {
  AppShellContent,
  type AppShellPageMetadata,
  useAppShellPage,
} from "./app-shell";

type Props = AppShellPageMetadata & { children: ReactNode };

export function ProtectedShell({ children, ...metadata }: Props) {
  const pathname = usePathname();
  const stableMetadata = useMemo(
    () => metadata,
    [metadata.actions, metadata.description, metadata.hideContentHeader, metadata.showContentHeader, metadata.showRouteBreadcrumb, metadata.title],
  );
  useAppShellPage(pathname, stableMetadata);

  return (
    <AppShellContent
      pathname={pathname}
      title={metadata.title}
      description={metadata.description}
      hideContentHeader={metadata.hideContentHeader ?? false}
      showContentHeader={metadata.showContentHeader ?? false}
    >
      {children}
    </AppShellContent>
  );
}

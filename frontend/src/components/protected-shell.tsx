"use client";

import { ReactNode } from "react";
import { usePathname } from "next/navigation";
import { AppShellContent, type AppShellPageMetadata } from "./app-shell";

type Props = AppShellPageMetadata & { children: ReactNode };

export function ProtectedShell({ children, ...metadata }: Props) {
  const pathname = usePathname();

  return (
    <AppShellContent
      pathname={pathname}
      title={metadata.title}
      description={metadata.description}
      actions={metadata.actions}
      hideContentHeader={metadata.hideContentHeader ?? false}
      showContentHeader={metadata.showContentHeader ?? false}
    >
      {children}
    </AppShellContent>
  );
}

"use client";

import type { ReactNode } from "react";
import { useAppShellPage } from "./app-shell";

type Props = {
  title: string;
  description?: string;
  actions?: ReactNode;
  showRouteBreadcrumb?: boolean;
  showContentHeader?: boolean;
  hideContentHeader?: boolean;
  children: ReactNode;
};

// Page-level metadata bridge for the stable shell owned by the protected layout.
export function ProtectedShell({ children, ...configuration }: Props) {
  useAppShellPage(configuration);
  return <>{children}</>;
}

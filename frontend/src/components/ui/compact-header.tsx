"use client";

import { ReactNode } from "react";
import { PageHeader } from "./page-header";

type Props = {
  title: ReactNode;
  controls?: ReactNode;
  actions?: ReactNode;
  className?: string;
};

export function CompactHeader({ title, controls, actions, className }: Props) {
  return (
    <PageHeader
      variant="compact"
      title={title}
      controls={controls}
      actions={actions}
      className={className}
    />
  );
}

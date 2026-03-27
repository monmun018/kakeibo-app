import React from "react";

type Props = {
  className?: string;
};

export function Skeleton({ className }: Props) {
  return <div className={`animate-pulse rounded-md bg-slate-200 ${className || ""}`} />;
}

"use client";

import { useEffect } from "react";
import { applyThemeToDocument } from "../lib/app-settings";

export function ThemeProvider({ children }: { children: React.ReactNode }) {
  useEffect(() => {
    applyThemeToDocument();
  }, []);

  return children;
}

"use client";

import { useEffect } from "react";
import { applyThemeToDocument, loadAppSettings } from "../lib/app-settings";

export function ThemeProvider({ children }: { children: React.ReactNode }) {
  useEffect(() => {
    const settings = loadAppSettings();
    applyThemeToDocument(settings.theme);
  }, []);

  return children;
}


"use client";

import { useSyncExternalStore } from "react";
import { applyThemeToDocument } from "../lib/app-settings";

function subscribeTheme() {
  applyThemeToDocument();
  return () => {};
}

const getSnapshot = () => true;
const getServerSnapshot = () => false;

export function ThemeProvider({ children }: { children: React.ReactNode }) {
  useSyncExternalStore(subscribeTheme, getSnapshot, getServerSnapshot);

  return children;
}

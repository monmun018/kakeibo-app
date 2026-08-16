"use client";

import { createContext, useContext, useEffect, useState, ReactNode } from "react";

export type ViewMode = "desktop" | "mobile";

const COOKIE_NAME = "kakeibo_view_mode";

type ViewModeContextType = {
  mode: ViewMode;
  setMode: (nextMode: ViewMode) => void;
  toggleMode: () => void;
};

const ViewModeContext = createContext<ViewModeContextType | null>(null);

function getCookie(name: string): string | null {
  if (typeof document === "undefined") return null;
  const match = document.cookie.match(new RegExp(`(^| )${name}=([^;]+)`));
  return match ? decodeURIComponent(match[2]) : null;
}

function setCookie(name: string, value: string, days = 365) {
  if (typeof document === "undefined") return;
  const date = new Date();
  date.setTime(date.getTime() + days * 24 * 60 * 60 * 1000);
  document.cookie = `${name}=${encodeURIComponent(value)};expires=${date.toUTCString()};path=/;SameSite=Lax`;
}

export function ViewModeProvider({
  initialMode,
  children,
}: {
  initialMode?: ViewMode;
  children: ReactNode;
}) {
  const [mode, setModeState] = useState<ViewMode>(() => {
    if (initialMode) return initialMode;
    const fromCookie = getCookie(COOKIE_NAME);
    if (fromCookie === "desktop" || fromCookie === "mobile") return fromCookie;
    if (typeof window !== "undefined" && window.innerWidth < 1024) return "mobile";
    return "desktop";
  });

  useEffect(() => {
    const fromCookie = getCookie(COOKIE_NAME);
    if (fromCookie === "desktop" || fromCookie === "mobile") {
      if (fromCookie !== mode) {
        setModeState(fromCookie);
      }
    }
  }, [mode]);

  const setMode = (nextMode: ViewMode) => {
    setModeState(nextMode);
    setCookie(COOKIE_NAME, nextMode);
  };

  const toggleMode = () => {
    setMode(mode === "desktop" ? "mobile" : "desktop");
  };

  return (
    <ViewModeContext.Provider value={{ mode, setMode, toggleMode }}>
      {children}
    </ViewModeContext.Provider>
  );
}

export function useViewMode() {
  const ctx = useContext(ViewModeContext);
  if (!ctx) {
    // Fallback for isolated components
    return {
      mode: "desktop" as ViewMode,
      setMode: () => {},
      toggleMode: () => {},
    };
  }
  return ctx;
}

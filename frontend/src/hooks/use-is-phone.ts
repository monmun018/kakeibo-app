"use client";

import { useEffect, useState } from "react";

/**
 * Lightweight device check to gate mobile-only UI without relying solely on viewport CSS.
 * Detects common mobile user agents and also falls back to width for responsive testing.
 */
export function useIsPhone() {
  const [isPhone, setIsPhone] = useState(false);

  useEffect(() => {
    const detect = () => {
      const ua = typeof navigator !== "undefined" ? navigator.userAgent.toLowerCase() : "";
      const uaPhone = /mobile|iphone|android|phone|ipod/.test(ua);
      const widthMatch =
        typeof window !== "undefined" && typeof window.matchMedia === "function"
          ? window.matchMedia("(max-width: 767px)").matches
          : false;
      setIsPhone(uaPhone || widthMatch);
    };

    detect();
    if (typeof window !== "undefined") {
      window.addEventListener("resize", detect);
      return () => window.removeEventListener("resize", detect);
    }
    return () => {};
  }, []);

  return isPhone;
}

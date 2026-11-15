import "./globals.css";
import type { Metadata, Viewport } from "next";
import type { ReactNode } from "react";
import { DeviceProvider } from "../components/device-provider";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationProvider } from "../components/notification-provider";
import { QueryProvider } from "../components/query-provider";
import { ThemeProvider } from "../components/theme-provider";
import { resolveServerDeviceState } from "../lib/server-device";

import { Plus_Jakarta_Sans, Noto_Sans_JP, Inter } from "next/font/google";

const plusJakartaSans = Plus_Jakarta_Sans({
  subsets: ["latin", "vietnamese"],
  weight: ["400", "500", "600", "700", "800"],
  variable: "--font-plus-jakarta-sans",
  display: "swap",
});

const notoSansJp = Noto_Sans_JP({
  subsets: ["latin"],
  weight: ["400", "500", "700"],
  variable: "--font-noto-sans-jp",
  display: "swap",
  preload: false,
});

const inter = Inter({
  subsets: ["latin"],
  weight: ["400", "500", "600", "700"],
  variable: "--font-inter",
  display: "swap",
  preload: false,
});

export const metadata: Metadata = {
  title: "Kakeibo",
  description: "Kakeibo MVP",
  manifest: "/manifest.webmanifest",
  appleWebApp: {
    capable: true,
    title: "Kakeibo",
    statusBarStyle: "default",
  },
};

export const viewport: Viewport = {
  width: "device-width",
  initialScale: 1,
  viewportFit: "cover",
  themeColor: "#f5f6f2",
};

export default async function RootLayout({ children }: { children: ReactNode }) {
  const { device, hasExplicitOverride } = await resolveServerDeviceState();

  return (
    <html
      lang="en"
      data-device={device}
      className={`bg-[var(--color-bg-canvas)] ${plusJakartaSans.variable} ${notoSansJp.variable} ${inter.variable}`}
    >
      <body className="min-h-screen bg-[var(--color-bg-canvas)] text-[var(--color-text-strong)]">
        <DeviceProvider device={device} locked={hasExplicitOverride}>
          <ThemeProvider>
            <QueryProvider>
              <I18nProvider>
                <NotificationProvider>{children}</NotificationProvider>
              </I18nProvider>
            </QueryProvider>
          </ThemeProvider>
        </DeviceProvider>
      </body>
    </html>
  );
}

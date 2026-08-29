import "./globals.css";
import type { Metadata, Viewport } from "next";
import type { ReactNode } from "react";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationCenter } from "../components/notification-center/NotificationCenter";
import { NotificationCenterProvider } from "../components/notification-center/notification-center-provider";
import { NotificationProvider } from "../components/notification-provider";
import { QueryProvider } from "../components/query-provider";
import { ThemeProvider } from "../components/theme-provider";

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
  themeColor: [
    { media: "(prefers-color-scheme: light)", color: "#f5f6f2" },
    { media: "(prefers-color-scheme: dark)", color: "#0b0f0d" },
  ],
};

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html
      lang="en"
      className={`bg-[var(--color-bg-canvas)] ${plusJakartaSans.variable} ${notoSansJp.variable} ${inter.variable}`}
    >
      <body className="min-h-screen bg-[var(--color-bg-canvas)] text-[var(--color-text-strong)]">
        <ThemeProvider>
          <QueryProvider>
            <I18nProvider>
              <NotificationCenterProvider>
                <NotificationProvider>
                  {children}
                  <NotificationCenter />
                </NotificationProvider>
              </NotificationCenterProvider>
            </I18nProvider>
          </QueryProvider>
        </ThemeProvider>
      </body>
    </html>
  );
}

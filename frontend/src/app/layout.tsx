import "./globals.css";
import { Noto_Sans_JP, Plus_Jakarta_Sans } from "next/font/google";
import type { ReactNode } from "react";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationProvider } from "../components/notification-provider";

const plusJakartaSans = Plus_Jakarta_Sans({
  subsets: ["latin"],
  weight: ["400", "500", "600", "700"],
  variable: "--font-plus-jakarta-sans",
});

const notoSansJp = Noto_Sans_JP({
  subsets: ["latin"],
  weight: ["400", "500", "700"],
  variable: "--font-noto-sans-jp",
});

export const metadata = {
  title: "Kakeibo",
  description: "Kakeibo MVP",
};

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="en" className="bg-[var(--color-bg-canvas)]">
      <body className={`${plusJakartaSans.variable} ${notoSansJp.variable} min-h-screen bg-[var(--color-bg-canvas)] text-[var(--color-text-strong)]`}>
        <I18nProvider>
          <NotificationProvider>{children}</NotificationProvider>
        </I18nProvider>
      </body>
    </html>
  );
}

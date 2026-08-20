import "./globals.css";
import type { ReactNode } from "react";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationCenter } from "../components/notification-center/NotificationCenter";
import { NotificationCenterProvider } from "../components/notification-center/notification-center-provider";
import { NotificationProvider } from "../components/notification-provider";
import { QueryProvider } from "../components/query-provider";
import { ThemeProvider } from "../components/theme-provider";

export const metadata = {
  title: "Kakeibo",
  description: "Kakeibo MVP",
};

export default function RootLayout({ children }: { children: ReactNode }) {
  return (
    <html lang="en" className="bg-[var(--color-bg-canvas)]">
      <head>
        <link rel="preconnect" href="https://fonts.googleapis.com" />
        <link rel="preconnect" href="https://fonts.gstatic.com" crossOrigin="" />
        <link
          rel="stylesheet"
          href="https://fonts.googleapis.com/css2?family=Be+Vietnam+Pro:wght@400;500;600;700&family=Inter:wght@400;500;600;700&family=Noto+Sans+JP:wght@400;500;700&family=Plus+Jakarta+Sans:wght@400;500;600;700;800&display=swap"
        />
      </head>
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

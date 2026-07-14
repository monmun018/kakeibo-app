import "./globals.css";
import { Be_Vietnam_Pro, Inter, Noto_Sans_JP, Plus_Jakarta_Sans } from "next/font/google";
import type { ReactNode } from "react";
import { cookies } from "next/headers";
import { I18nProvider } from "../components/i18n-provider";
import { NotificationProvider } from "../components/notification-provider";
import { ThemeProvider } from "../components/theme-provider";
import { LOCALE_COOKIE_NAME, resolveLocale } from "../i18n/locale-cookie";

const inter = Inter({
  subsets: ["latin"],
  weight: ["400", "500", "600", "700"],
  variable: "--font-inter",
});

const plusJakartaSans = Plus_Jakarta_Sans({
  subsets: ["latin"],
  weight: ["400", "500", "600", "700", "800"],
  variable: "--font-plus-jakarta-sans",
});

const beVietnamPro = Be_Vietnam_Pro({
  subsets: ["latin", "vietnamese"],
  weight: ["400", "500", "600", "700"],
  variable: "--font-be-vietnam-pro",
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

export default async function RootLayout({ children }: { children: ReactNode }) {
  const locale = resolveLocale((await cookies()).get(LOCALE_COOKIE_NAME)?.value);
  return (
    <html
      lang={locale}
      className={`${inter.variable} ${plusJakartaSans.variable} ${beVietnamPro.variable} ${notoSansJp.variable} bg-[var(--color-bg-canvas)]`}
    >
      <body className="min-h-screen bg-[var(--color-bg-canvas)] text-[var(--color-text-strong)]">
        <ThemeProvider>
          <I18nProvider initialLocale={locale}>
            <NotificationProvider>{children}</NotificationProvider>
          </I18nProvider>
        </ThemeProvider>
      </body>
    </html>
  );
}
